package com.example.hellomq.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Checkpoint {

    private String watcherId;
    private String resourceKind;
    private String namespace;
    private String lastProcessedResourceVersion;
    private LocalDateTime lastCheckpointTime;
    private Long eventsProcessed;

}

