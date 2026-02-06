package com.example.hellomq.service;

import com.example.hellomq.model.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.security.MessageDigest;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

@Service
@Slf4j
public class SessionTrackerService {

    @Value("${k8s.cluster.id:default-cluster}")
    private String clusterId;

    private final ObjectMapper objectMapper;

    // Track active sessions by sessionId
    private final Map<String, VeleroSession> activeSessions = new ConcurrentHashMap<>();

    // Track terminal sessions to prevent re-processing
    private final Set<String> terminalSessions = ConcurrentHashMap.newKeySet();

    public SessionTrackerService(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /**
     * Create or update a session from Velero Backup/Restore resource
     */
    public VeleroSession trackSession(String sessionType, String resourceName, String namespace,
                                       String resourceUid, Map<String, Object> status, Map<String, Object> spec,
                                       Map<String, String> labels, Map<String, String> annotations,
                                       String resourceVersion) {

        // Generate deterministic session ID: clusterId-uid
        String sessionId = generateSessionId(clusterId, resourceUid);

        // Check if session is already terminal - if so, don't update
        if (terminalSessions.contains(sessionId)) {
            log.debug("Session {} is already terminal, skipping update", sessionId);
            return activeSessions.get(sessionId);
        }

        VeleroSession session = activeSessions.computeIfAbsent(sessionId, id -> {
            VeleroSession newSession = VeleroSession.builder()
                    .sessionId(sessionId)
                    .clusterId(clusterId)
                    .resourceUid(resourceUid)
                    .sessionType(sessionType)
                    .resourceName(resourceName)
                    .namespace(namespace)
                    .lifecycle(SessionLifecycle.NEW)
                    .veleroPhase("New")
                    .startTime(LocalDateTime.now())
                    .labels(labels)
                    .annotations(annotations)
                    .resourceVersion(resourceVersion)
                    .progress(SessionProgress.builder().progressPercentage(0).build())
                    .summary(SessionSummary.builder().build())
                    .eventSequence(0L)
                    .build();

            log.info("Created new session: {} (clusterId={}, uid={}) for {} {}",
                    sessionId, clusterId, resourceUid, sessionType, resourceName);
            return newSession;
        });

        // Update session from status
        updateSessionFromStatus(session, status, spec);
        session.setResourceVersion(resourceVersion);

        // Mark as terminal if applicable
        if (isTerminalState(session.getLifecycle())) {
            terminalSessions.add(sessionId);
            log.info("Session {} reached terminal state: {}", sessionId, session.getLifecycle());
        }

        return session;
    }

    /**
     * Update session details from Velero resource status
     */
    private void updateSessionFromStatus(VeleroSession session, Map<String, Object> status, Map<String, Object> spec) {
        if (status == null) {
            return;
        }

        // Extract Velero phase
        String phase = (String) status.get("phase");
        session.setVeleroPhase(phase);

        // Map to session lifecycle
        SessionLifecycle newLifecycle = mapPhaseToLifecycle(phase, status);

        if (newLifecycle != session.getLifecycle()) {
            log.info("Session {} lifecycle changed: {} -> {} (Velero phase: {})",
                    session.getSessionId(), session.getLifecycle(), newLifecycle, phase);
            session.setLifecycle(newLifecycle);
        }

        // Update timestamps
        Object startTimestamp = status.get("startTimestamp");
        Object completionTimestamp = status.get("completionTimestamp");

        if (startTimestamp != null && session.getStartTime() == null) {
            session.setStartTime(parseTimestamp(startTimestamp.toString()));
        }

        if (completionTimestamp != null) {
            session.setEndTime(parseTimestamp(completionTimestamp.toString()));
            if (session.getStartTime() != null && session.getEndTime() != null) {
                Duration duration = Duration.between(session.getStartTime(), session.getEndTime());
                session.setDurationSeconds(duration.getSeconds());
            }
        }

        // Update progress
        updateProgress(session, status);

        // Update summary
        updateSummary(session, status);
    }

    /**
     * Update progress information including CSI snapshots
     */
    private void updateProgress(VeleroSession session, Map<String, Object> status) {
        SessionProgress progress = session.getProgress();
        if (progress == null) {
            progress = SessionProgress.builder().build();
            session.setProgress(progress);
        }

        // Extract progress details from status
        Object progressObj = status.get("progress");
        if (progressObj instanceof Map) {
            @SuppressWarnings("unchecked")
            Map<String, Object> progressMap = (Map<String, Object>) progressObj;

            progress.setTotalItems(getIntValue(progressMap, "totalItems"));
            progress.setItemsBackedUp(getIntValue(progressMap, "itemsBackedUp"));
            progress.setItemsRestored(getIntValue(progressMap, "itemsRestored"));
        }

        // Extract CSI snapshot info
        Object csiSnapshotsObj = status.get("csiVolumeSnapshotsAttempted");
        if (csiSnapshotsObj instanceof Number) {
            progress.setCsiSnapshotsAttempted(((Number) csiSnapshotsObj).intValue());
        }

        Object csiSnapshotsCompletedObj = status.get("csiVolumeSnapshotsCompleted");
        if (csiSnapshotsCompletedObj instanceof Number) {
            progress.setCsiSnapshotsCompleted(((Number) csiSnapshotsCompletedObj).intValue());
        }

        // Extract volume snapshot info
        Object volumeSnapshotsAttemptedObj = status.get("volumeSnapshotsAttempted");
        if (volumeSnapshotsAttemptedObj instanceof Number) {
            progress.setVolumeSnapshotsAttempted(((Number) volumeSnapshotsAttemptedObj).intValue());
        }

        Object volumeSnapshotsCompletedObj = status.get("volumeSnapshotsCompleted");
        if (volumeSnapshotsCompletedObj instanceof Number) {
            progress.setVolumeSnapshotsCompleted(((Number) volumeSnapshotsCompletedObj).intValue());
        }

        // Calculate progress percentage
        if (progress.getTotalItems() != null && progress.getTotalItems() > 0) {
            int processed = session.getSessionType().equals("BACKUP")
                ? (progress.getItemsBackedUp() != null ? progress.getItemsBackedUp() : 0)
                : (progress.getItemsRestored() != null ? progress.getItemsRestored() : 0);
            int percentage = (processed * 100) / progress.getTotalItems();
            progress.setProgressPercentage(Math.min(percentage, 100));
        }
    }

    /**
     * Update summary information
     */
    private void updateSummary(VeleroSession session, Map<String, Object> status) {
        SessionSummary summary = session.getSummary();
        if (summary == null) {
            summary = SessionSummary.builder().build();
            session.setSummary(summary);
        }

        summary.setPhase((String) status.get("phase"));

        // Extract errors and warnings
        Object errorsObj = status.get("errors");
        if (errorsObj instanceof Number) {
            summary.setTotalErrors(((Number) errorsObj).intValue());
        }

        Object warningsObj = status.get("warnings");
        if (warningsObj instanceof Number) {
            summary.setTotalWarnings(((Number) warningsObj).intValue());
        }

        // Extract validation errors
        Object validationErrorsObj = status.get("validationErrors");
        if (validationErrorsObj instanceof List) {
            @SuppressWarnings("unchecked")
            List<String> errors = (List<String>) validationErrorsObj;
            summary.setErrors(errors);
        }

        // Extract backup-specific info
        if (session.getSessionType().equals("BACKUP")) {
            summary.setBackupStorageLocation((String) status.get("storageLocation"));
            summary.setVolumeSnapshotLocation((String) status.get("volumeSnapshotLocation"));
        }
    }

    /**
     * Get session by ID
     */
    public VeleroSession getSession(String sessionId) {
        return activeSessions.get(sessionId);
    }

    /**
     * Check if session state has changed (for idempotency)
     */
    public boolean hasStateChanged(VeleroSession session) {
        try {
            String currentStateHash = calculateStateHash(session);

            if (session.getLastPublishedState() == null ||
                !session.getLastPublishedState().equals(currentStateHash)) {
                session.setLastPublishedState(currentStateHash);
                session.setEventSequence(session.getEventSequence() + 1);
                return true;
            }

            return false;
        } catch (Exception e) {
            log.error("Failed to calculate state hash: {}", e.getMessage());
            return true; // Publish on error to be safe
        }
    }

    /**
     * Check if session is in terminal state
     */
    public boolean isTerminalState(SessionLifecycle lifecycle) {
        return lifecycle == SessionLifecycle.COMPLETED ||
               lifecycle == SessionLifecycle.FAILED ||
               lifecycle == SessionLifecycle.PARTIAL;
    }

    /**
     * Check if session should publish events (non-terminal only)
     */
    public boolean shouldPublishEvents(String sessionId) {
        return !terminalSessions.contains(sessionId);
    }

    /**
     * Generate deterministic session ID from cluster ID and resource UID
     */
    private String generateSessionId(String clusterId, String resourceUid) {
        return clusterId + "-" + resourceUid;
    }

    /**
     * Map Velero phase to SessionLifecycle with warnings consideration
     */
    private SessionLifecycle mapPhaseToLifecycle(String phase, Map<String, Object> status) {
        if (phase == null) {
            return SessionLifecycle.NEW;
        }

        switch (phase) {
            case "New":
            case "":
                return SessionLifecycle.NEW;
            case "InProgress":
                return SessionLifecycle.RUNNING;
            case "Completed":
                // Check for warnings to determine PARTIAL vs COMPLETED
                Object warningsObj = status.get("warnings");
                if (warningsObj instanceof Number && ((Number) warningsObj).intValue() > 0) {
                    return SessionLifecycle.PARTIAL;
                }
                return SessionLifecycle.COMPLETED;
            case "Failed":
            case "FailedValidation":
                return SessionLifecycle.FAILED;
            case "PartiallyFailed":
                return SessionLifecycle.PARTIAL;
            default:
                log.warn("Unknown Velero phase: {}, defaulting to NEW", phase);
                return SessionLifecycle.NEW;
        }
    }

    /**
     * Calculate hash of session state for idempotency
     */
    private String calculateStateHash(VeleroSession session) throws Exception {
        // Create state object with relevant fields
        Map<String, Object> state = new HashMap<>();
        state.put("lifecycle", session.getLifecycle());
        state.put("phase", session.getVeleroPhase());
        state.put("resourceVersion", session.getResourceVersion());
        state.put("progress", session.getProgress());
        state.put("summary", session.getSummary());

        String stateJson = objectMapper.writeValueAsString(state);

        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        byte[] hash = digest.digest(stateJson.getBytes());

        StringBuilder hexString = new StringBuilder();
        for (byte b : hash) {
            String hex = Integer.toHexString(0xff & b);
            if (hex.length() == 1) hexString.append('0');
            hexString.append(hex);
        }

        return hexString.toString();
    }

    /**
     * Parse timestamp string to LocalDateTime
     */
    private LocalDateTime parseTimestamp(String timestamp) {
        try {
            return LocalDateTime.parse(timestamp.replace("Z", ""));
        } catch (Exception e) {
            log.warn("Failed to parse timestamp: {}", timestamp);
            return LocalDateTime.now();
        }
    }

    /**
     * Get integer value from map
     */
    private Integer getIntValue(Map<String, Object> map, String key) {
        Object value = map.get(key);
        if (value instanceof Number) {
            return ((Number) value).intValue();
        }
        return null;
    }

    /**
     * Clean up completed sessions (for memory management)
     */
    public void cleanupCompletedSessions(int maxAgeMinutes) {
        LocalDateTime cutoff = LocalDateTime.now().minusMinutes(maxAgeMinutes);
        activeSessions.entrySet().removeIf(entry -> {
            VeleroSession session = entry.getValue();
            boolean isTerminal = isTerminalState(session.getLifecycle());
            boolean isOld = session.getEndTime() != null && session.getEndTime().isBefore(cutoff);

            if (isTerminal && isOld) {
                log.info("Cleaning up session: {}", session.getSessionId());
                terminalSessions.remove(session.getSessionId());
                return true;
            }
            return false;
        });
    }
}

