package com.example.hellomq.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class SessionEvent {

    private String eventId;
    private String eventType; // STATUS, PROGRESS, LOG, COMPLETION
    private String sessionId;
    private String sessionType; // BACKUP or RESTORE
    private LocalDateTime timestamp;
    private Integer eventVersion; // For event versioning

    // Session information
    private VeleroSession session;

    // Log information (for LOG events)
    private String logLevel; // INFO, WARN, ERROR
    private String logMessage;

    // Metadata
    private String namespace;
    private String resourceName;
    private String resourceVersion;
}

