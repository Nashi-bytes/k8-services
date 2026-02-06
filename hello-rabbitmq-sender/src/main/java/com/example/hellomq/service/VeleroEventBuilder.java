package com.example.hellomq.service;

import com.example.hellomq.model.ResourceDetails;
import com.example.hellomq.model.VeleroBackupEvent;
import com.example.hellomq.model.VolumeDetail;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class VeleroEventBuilder {

    private final ObjectMapper objectMapper;

    /**
     * Build VeleroBackupEvent from raw Velero resource
     */
    public VeleroBackupEvent buildEvent(Map<String, Object> resourceMap, String kind) {
        @SuppressWarnings("unchecked")
        Map<String, Object> metadata = (Map<String, Object>) resourceMap.get("metadata");

        @SuppressWarnings("unchecked")
        Map<String, Object> spec = (Map<String, Object>) resourceMap.get("spec");

        @SuppressWarnings("unchecked")
        Map<String, Object> status = (Map<String, Object>) resourceMap.get("status");

        String apiVersion = (String) resourceMap.getOrDefault("apiVersion", "velero.io/v1");

        // Extract volume details
        List<VolumeDetail> volumeDetails = extractVolumeDetails(status);

        // Extract resource details (namespaces)
        ResourceDetails resourceDetails = extractResourceDetails(spec, status);

        return VeleroBackupEvent.builder()
                .kind(kind)
                .apiVersion(apiVersion)
                .metadata(metadata)
                .spec(spec)
                .status(status)
                .volumeDetails(volumeDetails)
                .resourceDetails(resourceDetails)
                .build();
    }

    /**
     * Extract volume details from Velero status
     */
    private List<VolumeDetail> extractVolumeDetails(Map<String, Object> status) {
        List<VolumeDetail> volumeDetails = new ArrayList<>();

        if (status == null) {
            return volumeDetails;
        }

        try {
            // Try to extract from volumeSnapshotsAttempted or similar fields
            // This is a placeholder - actual implementation depends on Velero API structure
            Object csiSnapshotsCompleted = status.get("csiVolumeSnapshotsCompleted");

            if (csiSnapshotsCompleted instanceof Number && ((Number) csiSnapshotsCompleted).intValue() > 0) {
                // Try to get snapshot details if available in status
                @SuppressWarnings("unchecked")
                List<Map<String, Object>> volumeSnapshots = (List<Map<String, Object>>) status.get("volumeSnapshots");

                if (volumeSnapshots != null) {
                    for (Map<String, Object> snapshot : volumeSnapshots) {
                        VolumeDetail detail = VolumeDetail.builder()
                                .name((String) snapshot.get("name"))
                                .size((String) snapshot.getOrDefault("size", "Unknown"))
                                .sourceType("CSI Snapshot")
                                .build();
                        volumeDetails.add(detail);
                    }
                }
            }
        } catch (Exception e) {
            log.warn("Failed to extract volume details: {}", e.getMessage());
        }

        return volumeDetails;
    }

    /**
     * Extract resource details (namespaces) from spec
     */
    private ResourceDetails extractResourceDetails(Map<String, Object> spec, Map<String, Object> status) {
        List<String> namespaces = new ArrayList<>();

        if (spec == null) {
            return ResourceDetails.builder().namespaces(namespaces).build();
        }

        try {
            // Extract included namespaces from spec
            @SuppressWarnings("unchecked")
            List<String> includedNamespaces = (List<String>) spec.get("includedNamespaces");

            if (includedNamespaces != null && !includedNamespaces.isEmpty()) {
                // If it's "*", we need to get actual namespaces from backup results
                if (includedNamespaces.contains("*")) {
                    // Try to extract from status if available
                    if (status != null) {
                        @SuppressWarnings("unchecked")
                        Map<String, Object> backupResourceList = (Map<String, Object>) status.get("backupResourceList");
                        if (backupResourceList != null) {
                            @SuppressWarnings("unchecked")
                            List<String> backedUpNamespaces = (List<String>) backupResourceList.get("namespaces");
                            if (backedUpNamespaces != null) {
                                namespaces.addAll(backedUpNamespaces);
                            }
                        }
                    }
                } else {
                    namespaces.addAll(includedNamespaces);
                }
            }
        } catch (Exception e) {
            log.warn("Failed to extract namespace details: {}", e.getMessage());
        }

        return ResourceDetails.builder().namespaces(namespaces).build();
    }
}

