package com.example.hellomq.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class VeleroBackupEvent {

    private String kind; // "Backup" or "Restore"
    private Map<String, Object> spec;
    private Map<String, Object> status;
    private Map<String, Object> metadata;
    private String apiVersion;
    private List<VolumeDetail> volumeDetails;
    private ResourceDetails resourceDetails;
}

