package com.mrbean.backend.cluster.dto;

import com.mrbean.backend.cluster.entity.ClusterStatus;
import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@Builder
public class ClusterResponse {

    private String clusterId;

    private String leaderUserId;

    private Integer memberCount;

    private Double averageSeverity;

    private Integer maxSeverity;

    private Double centerLatitude;

    private Double centerLongitude;

    private ClusterStatus status;

    private LocalDateTime lastSync;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;

}