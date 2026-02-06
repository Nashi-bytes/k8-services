package com.example.hellomq.service;

import com.example.hellomq.model.K8sEvent;
import com.example.hellomq.model.SessionEvent;
import com.example.hellomq.model.VeleroBackupEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.retry.annotation.Backoff;
import org.springframework.retry.annotation.Retryable;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
public class EventRelayService {

    private final RabbitTemplate rabbitTemplate;
    private final CheckpointStoreService checkpointStoreService;

    @Value("${rabbitmq.exchange.name:k8s-events-exchange}")
    private String exchangeName;

    @Value("${rabbitmq.routing.key:k8s.events}")
    private String routingKey;

    @Value("${rabbitmq.routing.key.session:k8s.session.events}")
    private String sessionRoutingKey;

    @Value("${retry.max.attempts:3}")
    private int maxRetryAttempts;

    /**
     * Send Velero backup/restore event to RabbitMQ
     */
    @Retryable(
            maxAttempts = 3,
            backoff = @Backoff(delay = 1000, multiplier = 2)
    )
    public void sendVeleroEvent(VeleroBackupEvent event, String sessionType, String resourceVersion) {
        try {
            rabbitTemplate.convertAndSend(exchangeName, sessionRoutingKey, event);
            log.info("Successfully sent Velero {} event to RabbitMQ: {} - Phase: {}",
                    event.getKind(),
                    event.getMetadata().get("name"),
                    event.getStatus() != null ? event.getStatus().get("phase") : "N/A");

            // Update checkpoint after successful send
            checkpointStoreService.updateResourceVersion(
                    sessionType.toLowerCase() + "-watcher",
                    sessionType,
                    resourceVersion
            );
        } catch (Exception e) {
            log.error("Failed to send Velero event to RabbitMQ: {} - Error: {}",
                    event.getMetadata().get("name"), e.getMessage());
            throw e;
        }
    }

    /**
     * Send session event to RabbitMQ
     */
    @Retryable(
            maxAttempts = 3,
            backoff = @Backoff(delay = 1000, multiplier = 2)
    )
    public void sendSessionEvent(SessionEvent event) {
        try {
            rabbitTemplate.convertAndSend(exchangeName, sessionRoutingKey, event);
            log.info("Successfully sent {} event to RabbitMQ: Session {} [{}] - Lifecycle: {}",
                    event.getEventType(),
                    event.getSessionId(),
                    event.getSessionType(),
                    event.getSession() != null ? event.getSession().getLifecycle() : "N/A");

            // Update checkpoint after successful send
            if (event.getSession() != null) {
                checkpointStoreService.updateResourceVersion(
                        event.getSessionType().toLowerCase() + "-watcher",
                        event.getSessionType(),
                        event.getResourceVersion()
                );
            }
        } catch (Exception e) {
            log.error("Failed to send session event to RabbitMQ: {} {} - Error: {}",
                    event.getEventType(), event.getSessionId(), e.getMessage());
            throw e;
        }
    }

    /**
     * Send generic K8s event to RabbitMQ (legacy support)
     */
    @Retryable(
            maxAttempts = 3,
            backoff = @Backoff(delay = 1000, multiplier = 2)
    )
    public void sendEvent(K8sEvent event) {
        try {
            rabbitTemplate.convertAndSend(exchangeName, routingKey, event);
            log.info("Successfully sent event to RabbitMQ: {} {} {}",
                    event.getEventType(), event.getResourceKind(), event.getResourceName());

            // Update checkpoint after successful send
            checkpointStoreService.updateResourceVersion(
                    event.getResourceKind().toLowerCase() + "-watcher",
                    event.getResourceKind(),
                    event.getResourceVersion()
            );
        } catch (Exception e) {
            log.error("Failed to send event to RabbitMQ: {} {} {} - Error: {}",
                    event.getEventType(), event.getResourceKind(), event.getResourceName(), e.getMessage());

            // Increment retry count
            event.setRetryCount(event.getRetryCount() + 1);

            // If max retries exceeded, it will go to DLQ
            if (event.getRetryCount() >= maxRetryAttempts) {
                log.error("Max retry attempts reached for event: {} {} {}",
                        event.getEventType(), event.getResourceKind(), event.getResourceName());
            }
            throw e;
        }
    }
}
