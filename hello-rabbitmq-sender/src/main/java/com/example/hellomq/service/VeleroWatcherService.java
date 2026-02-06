package com.example.hellomq.service;

import com.example.hellomq.model.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.fabric8.kubernetes.api.model.GenericKubernetesResource;
import io.fabric8.kubernetes.client.KubernetesClient;
import io.fabric8.kubernetes.client.Watcher;
import io.fabric8.kubernetes.client.WatcherException;
import io.fabric8.kubernetes.client.dsl.base.CustomResourceDefinitionContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import jakarta.annotation.PreDestroy;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@Service
@RequiredArgsConstructor
@Slf4j
public class VeleroWatcherService {

    private final KubernetesClient kubernetesClient;
    private final SessionTrackerService sessionTrackerService;
    private final EventRelayService eventRelayService;
    private final CheckpointStoreService checkpointStoreService;
    private final ObjectMapper objectMapper;
    private final VeleroEventBuilder veleroEventBuilder;

    @Value("${k8s.watch.enabled:true}")
    private boolean watchEnabled;

    @Value("${k8s.watch.namespace:velero}")
    private String namespace;

    @Value("${velero.watch.backups:true}")
    private boolean watchBackups;

    @Value("${velero.watch.restores:true}")
    private boolean watchRestores;

    private final ExecutorService executorService = Executors.newFixedThreadPool(2);

    private static final String VELERO_GROUP = "velero.io";
    private static final String VELERO_VERSION = "v1";
    private static final int EVENT_VERSION = 1;

    @EventListener(ApplicationReadyEvent.class)
    public void startWatching() {
        if (!watchEnabled) {
            log.info("K8s watching is disabled");
            return;
        }

        log.info("Starting Velero CRD watchers for namespace: {}", namespace);

        if (watchBackups) {
            startWatcher("backups", "BACKUP");
        }
        if (watchRestores) {
            startWatcher("restores", "RESTORE");
        }
    }

    private void startWatcher(String plural, String sessionType) {
        executorService.submit(() -> {
            log.info("Starting watcher for Velero {} (Session Type: {})", plural, sessionType);

            CustomResourceDefinitionContext crdContext = new CustomResourceDefinitionContext.Builder()
                    .withGroup(VELERO_GROUP)
                    .withVersion(VELERO_VERSION)
                    .withScope("Namespaced")
                    .withPlural(plural)
                    .build();

            while (!Thread.currentThread().isInterrupted()) {
                try {
                    String resourceVersion = getLastResourceVersion(sessionType);

                    log.info("Starting watch for {} from resourceVersion: {}", sessionType, resourceVersion);

                    kubernetesClient.genericKubernetesResources(crdContext)
                            .inNamespace(namespace)
                            .watch(new Watcher<GenericKubernetesResource>() {
                                @Override
                                public void eventReceived(Action action, GenericKubernetesResource resource) {
                                    try {
                                        processSessionEvent(action, resource, sessionType);
                                    } catch (Exception e) {
                                        log.error("Error processing watch event for {}: {}", sessionType, e.getMessage(), e);
                                    }
                                }

                                @Override
                                public void onClose(WatcherException cause) {
                                    if (cause != null) {
                                        log.error("Watcher closed for {} with error: {}", sessionType, cause.getMessage());
                                        if (cause.isHttpGone()) {
                                            log.warn("Resource version too old for {}, resetting checkpoint", sessionType);
                                            clearCheckpoint(sessionType);
                                        }
                                    } else {
                                        log.info("Watcher closed for {}", sessionType);
                                    }
                                }
                            });

                    Thread.sleep(5000);
                    log.info("Reconnecting {} watcher...", sessionType);

                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                } catch (Exception e) {
                    log.error("Exception in {} watcher: {}", sessionType, e.getMessage(), e);
                    try {
                        Thread.sleep(5000);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
            }

            log.info("Watcher for {} stopped", sessionType);
        });
    }

    private void processSessionEvent(Watcher.Action action, GenericKubernetesResource resource, String sessionType) {
        try {
            Map<String, Object> resourceMap = objectMapper.convertValue(resource, Map.class);

            // Extract metadata
            @SuppressWarnings("unchecked")
            Map<String, Object> metadata = (Map<String, Object>) resourceMap.get("metadata");
            String resourceName = (String) metadata.get("name");
            String resourceUid = (String) metadata.get("uid");
            String resourceVersion = (String) metadata.get("resourceVersion");

            @SuppressWarnings("unchecked")
            Map<String, String> labels = (Map<String, String>) metadata.getOrDefault("labels", new HashMap<>());

            @SuppressWarnings("unchecked")
            Map<String, String> annotations = (Map<String, String>) metadata.getOrDefault("annotations", new HashMap<>());

            // Extract spec and status
            @SuppressWarnings("unchecked")
            Map<String, Object> status = (Map<String, Object>) resourceMap.get("status");

            @SuppressWarnings("unchecked")
            Map<String, Object> spec = (Map<String, Object>) resourceMap.get("spec");

            // Log the raw status for debugging
            log.info("Processing {} {} - Status: {}", sessionType, resourceName, status);

            // Skip if status is null or completely empty
            if (status == null || status.isEmpty()) {
                log.info("SKIPPED: {} {} - status is null or completely empty", sessionType, resourceName);
                return;
            }

            // If status exists but has no phase, also skip (Velero hasn't started)
            Object phaseObj = status.get("phase");
            if (phaseObj == null || phaseObj.toString().trim().isEmpty()) {
                log.info("SKIPPED: {} {} - status.phase is null or empty. Status keys: {}",
                        sessionType, resourceName, status.keySet());
                return;
            }

            log.info("Phase check PASSED for {} {} - Phase: {}", sessionType, resourceName, phaseObj);

            // Track session for state management
            VeleroSession session = sessionTrackerService.trackSession(
                    sessionType, resourceName, metadata.get("namespace").toString(), resourceUid,
                    status, spec, labels, annotations, resourceVersion);

            log.info("Session tracked: {} - Lifecycle: {}, Terminal: {}",
                    session.getSessionId(), session.getLifecycle(),
                    sessionTrackerService.isTerminalState(session.getLifecycle()));

            // Check if state has changed (idempotency) - do this BEFORE checking terminal state
            boolean stateChanged = sessionTrackerService.hasStateChanged(session);

            // CRITICAL: Skip only if terminal AND state hasn't changed
            // This allows terminal sessions (like FailedValidation) to publish at least once
            if (!sessionTrackerService.shouldPublishEvents(session.getSessionId()) && !stateChanged) {
                log.info("SKIPPED: Session {} is terminal and state unchanged, skipping event publication", session.getSessionId());
                return;
            }

            if (!stateChanged) {
                log.info("SKIPPED: Session {} state unchanged, skipping duplicate event", session.getSessionId());
                return;
            }

            log.info("All checks PASSED - Building and sending event for {} {}", sessionType, resourceName);

            // Build full Velero event with kind, spec, status, metadata
            String kind = sessionType.equals("BACKUP") ? "Backup" : "Restore";
            VeleroBackupEvent veleroEvent = veleroEventBuilder.buildEvent(resourceMap, kind);

            // Send the full Velero resource structure to RabbitMQ
            eventRelayService.sendVeleroEvent(veleroEvent, sessionType, resourceVersion);

            // Check if session just became terminal - send one final completion event
            if (sessionTrackerService.isTerminalState(session.getLifecycle())) {
                log.info("Session {} reached terminal state: {}, sent final event",
                        session.getSessionId(), session.getLifecycle());
            }

            log.debug("Processed Velero {} event: {} - Phase: {}, Sequence: {}",
                    kind, resourceName,
                    status != null ? status.get("phase") : "N/A",
                    session.getEventSequence());

        } catch (Exception e) {
            log.error("Failed to process Velero event for {}: {}", sessionType, e.getMessage(), e);
        }
    }

    /**
     * Determine the event type for non-terminal sessions
     */
    private String determineEventType(VeleroSession session) {
        SessionLifecycle lifecycle = session.getLifecycle();

        if (lifecycle == SessionLifecycle.NEW) {
            return "STATUS";
        } else if (lifecycle == SessionLifecycle.RUNNING) {
            return "PROGRESS";
        }

        // Should not reach here for non-terminal sessions
        return "STATUS";
    }

    /**
     * Emit log events for errors and warnings
     */
    private void emitLogEvents(VeleroSession session, SessionEvent baseEvent) {
        SessionSummary summary = session.getSummary();
        if (summary == null) {
            return;
        }

        // Emit error log events
        if (summary.getErrors() != null && !summary.getErrors().isEmpty()) {
            for (String error : summary.getErrors()) {
                SessionEvent logEvent = SessionEvent.builder()
                        .eventId(UUID.randomUUID().toString())
                        .eventType("LOG")
                        .sessionId(session.getSessionId())
                        .sessionType(session.getSessionType())
                        .timestamp(LocalDateTime.now())
                        .eventVersion(EVENT_VERSION)
                        .logLevel("ERROR")
                        .logMessage(error)
                        .namespace(baseEvent.getNamespace())
                        .resourceName(baseEvent.getResourceName())
                        .resourceVersion(baseEvent.getResourceVersion())
                        .build();

                try {
                    eventRelayService.sendSessionEvent(logEvent);
                } catch (Exception e) {
                    log.error("Failed to send log event: {}", e.getMessage());
                }
            }
        }

        // Emit warning log events
        if (summary.getWarnings() != null && !summary.getWarnings().isEmpty()) {
            for (String warning : summary.getWarnings()) {
                SessionEvent logEvent = SessionEvent.builder()
                        .eventId(UUID.randomUUID().toString())
                        .eventType("LOG")
                        .sessionId(session.getSessionId())
                        .sessionType(session.getSessionType())
                        .timestamp(LocalDateTime.now())
                        .eventVersion(EVENT_VERSION)
                        .logLevel("WARN")
                        .logMessage(warning)
                        .namespace(baseEvent.getNamespace())
                        .resourceName(baseEvent.getResourceName())
                        .resourceVersion(baseEvent.getResourceVersion())
                        .build();

                try {
                    eventRelayService.sendSessionEvent(logEvent);
                } catch (Exception e) {
                    log.error("Failed to send log event: {}", e.getMessage());
                }
            }
        }
    }

    /**
     * Emit completion event with full summary
     */
    private void emitCompletionEvent(VeleroSession session, String resourceName,
                                      String namespace, String resourceVersion) {
        SessionEvent completionEvent = SessionEvent.builder()
                .eventId(UUID.randomUUID().toString())
                .eventType("COMPLETION")
                .sessionId(session.getSessionId())
                .sessionType(session.getSessionType())
                .timestamp(LocalDateTime.now())
                .eventVersion(EVENT_VERSION)
                .session(session)
                .namespace(namespace)
                .resourceName(resourceName)
                .resourceVersion(resourceVersion)
                .logLevel("INFO")
                .logMessage(buildCompletionMessage(session))
                .build();

        try {
            eventRelayService.sendSessionEvent(completionEvent);
            log.info("Sent completion event for session {}: {}",
                    session.getSessionId(), session.getLifecycle());
        } catch (Exception e) {
            log.error("Failed to send completion event: {}", e.getMessage());
        }
    }

    /**
     * Build completion message with summary
     */
    private String buildCompletionMessage(VeleroSession session) {
        SessionSummary summary = session.getSummary();
        if (summary == null) {
            return String.format("Session %s completed with status: %s",
                    session.getSessionId(), session.getLifecycle());
        }

        return String.format("Session %s completed with status: %s. " +
                "Items processed: %d, Errors: %d, Warnings: %d, Duration: %ds",
                session.getSessionId(),
                session.getLifecycle(),
                session.getSessionType().equals("BACKUP") ?
                        (summary.getTotalItemsBackedUp() != null ? summary.getTotalItemsBackedUp() : 0) :
                        (summary.getTotalItemsRestored() != null ? summary.getTotalItemsRestored() : 0),
                summary.getTotalErrors() != null ? summary.getTotalErrors() : 0,
                summary.getTotalWarnings() != null ? summary.getTotalWarnings() : 0,
                session.getDurationSeconds() != null ? session.getDurationSeconds() : 0);
    }

    /**
     * Check if lifecycle is in terminal state
     */
    private boolean isTerminalState(SessionLifecycle lifecycle) {
        return lifecycle == SessionLifecycle.COMPLETED ||
               lifecycle == SessionLifecycle.FAILED ||
               lifecycle == SessionLifecycle.PARTIAL;
    }

    private String getLastResourceVersion(String sessionType) {
        var checkpoint = checkpointStoreService.getCheckpoint(
                sessionType.toLowerCase() + "-watcher", sessionType);
        if (checkpoint != null && checkpoint.getLastProcessedResourceVersion() != null) {
            log.info("Resuming {} watcher from resourceVersion: {}",
                    sessionType, checkpoint.getLastProcessedResourceVersion());
            return checkpoint.getLastProcessedResourceVersion();
        }
        return null;
    }

    private void clearCheckpoint(String sessionType) {
        checkpointStoreService.saveCheckpoint(
                Checkpoint.builder()
                        .watcherId(sessionType.toLowerCase() + "-watcher")
                        .resourceKind(sessionType)
                        .lastProcessedResourceVersion(null)
                        .eventsProcessed(0L)
                        .build()
        );
    }

    /**
     * Periodic cleanup of old sessions
     */
    @Scheduled(fixedRate = 300000) // Every 5 minutes
    public void cleanupSessions() {
        sessionTrackerService.cleanupCompletedSessions(60); // Keep for 1 hour
    }

    @PreDestroy
    public void shutdown() {
        log.info("Shutting down Velero watchers...");
        executorService.shutdownNow();
    }
}
