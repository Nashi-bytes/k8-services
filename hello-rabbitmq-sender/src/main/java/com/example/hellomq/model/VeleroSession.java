package com.example.hellomq.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class VeleroSession {

    private String sessionId; // Deterministic: clusterId-uid
    private String clusterId;
    private String resourceUid; // Velero CR metadata.uid
    private String sessionType; // BACKUP or RESTORE
    private String resourceName;
    private String namespace;
    private SessionLifecycle lifecycle;
    private String veleroPhase; // Raw Velero phase
    private LocalDateTime startTime;
    private LocalDateTime endTime;
    private Long durationSeconds;

    // Progress tracking
    private SessionProgress progress;

    // Summary
    private SessionSummary summary;

    // Metadata
    private Map<String, String> labels;
    private Map<String, String> annotations;
    private String resourceVersion;

    // State tracking for idempotency
    private String lastPublishedState; // Hash of last published state
    private Long eventSequence; // Sequence number for ordering
}
