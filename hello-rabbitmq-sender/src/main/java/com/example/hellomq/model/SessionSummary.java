package com.example.hellomq.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class SessionSummary {

    private Integer totalItemsBackedUp;
    private Integer totalItemsRestored;
    private Integer totalErrors;
    private Integer totalWarnings;

    private List<String> errors;
    private List<String> warnings;

    private String backupStorageLocation;
    private String volumeSnapshotLocation;

    private Long backupSizeBytes;
    private String phase; // New, InProgress, Completed, Failed, PartiallyFailed
}

