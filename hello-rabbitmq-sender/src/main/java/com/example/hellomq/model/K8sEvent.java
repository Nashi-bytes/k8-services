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
public class K8sEvent {

    private String eventId;
    private String eventType; // ADDED, MODIFIED, DELETED
    private String resourceKind; // Backup, Restore, Schedule, BackupStorageLocation
    private String resourceName;
    private String namespace;
    private String resourceVersion;
    private LocalDateTime timestamp;
    private Map<String, Object> resourceSpec;
    private Map<String, Object> resourceStatus;
    private Map<String, String> labels;
    private Map<String, String> annotations;
    private String phase; // New, InProgress, Completed, Failed, etc.
    private Integer retryCount;

}

