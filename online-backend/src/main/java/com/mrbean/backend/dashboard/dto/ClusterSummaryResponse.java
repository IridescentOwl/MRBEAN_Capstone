package com.mrbean.backend.dashboard.dto;

import com.mrbean.backend.cluster.entity.ClusterStatus;
import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@Builder
public class ClusterSummaryResponse {

    private String clusterId;

    private int memberCount;

    private double averageSeverity;

    private int maxSeverity;

    private double centerLatitude;

    private double centerLongitude;

    private ClusterStatus status;

    private LocalDateTime lastSync;
}