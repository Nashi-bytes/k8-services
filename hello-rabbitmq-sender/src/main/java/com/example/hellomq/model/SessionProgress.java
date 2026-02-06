package com.example.hellomq.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class SessionProgress {

    private Integer totalItems;
    private Integer itemsBackedUp;
    private Integer itemsRestored;

    // CSI Snapshot tracking
    private Integer csiSnapshotsAttempted;
    private Integer csiSnapshotsCompleted;

    // Volume tracking
    private Integer totalVolumes;
    private Integer volumesProcessed;
    private Integer volumeSnapshotsAttempted;
    private Integer volumeSnapshotsCompleted;

    // Progress percentage
    private Integer progressPercentage;
}
