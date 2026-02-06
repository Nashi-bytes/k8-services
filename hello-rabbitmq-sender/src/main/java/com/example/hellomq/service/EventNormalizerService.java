package com.example.hellomq.service;

import com.example.hellomq.model.K8sEvent;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.fabric8.kubernetes.api.model.HasMetadata;
import io.fabric8.kubernetes.api.model.ObjectMeta;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class EventNormalizerService {

    private final ObjectMapper objectMapper;

    public K8sEvent normalizeEvent(String eventType, HasMetadata resource) {
        try {
            ObjectMeta metadata = resource.getMetadata();

            K8sEvent event = K8sEvent.builder()
                    .eventId(UUID.randomUUID().toString())
                    .eventType(eventType)
                    .resourceKind(resource.getKind())
                    .resourceName(metadata != null ? metadata.getName() : "unknown")
                    .namespace(metadata != null ? metadata.getNamespace() : "default")
                    .resourceVersion(metadata != null ? metadata.getResourceVersion() : "0")
                    .timestamp(LocalDateTime.now())
                    .labels(metadata != null ? metadata.getLabels() : new HashMap<>())
                    .annotations(metadata != null ? metadata.getAnnotations() : new HashMap<>())
                    .retryCount(0)
                    .build();

            // Extract spec and status using reflection
            try {
                Object spec = resource.getClass().getMethod("getSpec").invoke(resource);
                if (spec != null) {
                    Map<String, Object> specMap = objectMapper.convertValue(spec, Map.class);
                    event.setResourceSpec(specMap);
                }
            } catch (Exception e) {
                log.debug("No spec found for resource: {}", resource.getKind());
            }

            try {
                Object status = resource.getClass().getMethod("getStatus").invoke(resource);
                if (status != null) {
                    Map<String, Object> statusMap = objectMapper.convertValue(status, Map.class);
                    event.setResourceStatus(statusMap);

                    // Extract phase if available
                    if (statusMap.containsKey("phase")) {
                        event.setPhase(statusMap.get("phase").toString());
                    }
                }
            } catch (Exception e) {
                log.debug("No status found for resource: {}", resource.getKind());
            }

            log.debug("Normalized event: {} {} {}", eventType, event.getResourceKind(), event.getResourceName());
            return event;
        } catch (Exception e) {
            log.error("Failed to normalize event: {}", e.getMessage(), e);
            throw new RuntimeException("Event normalization failed", e);
        }
    }
}
