package com.mrbean.backend.cluster.mapper;

import com.mrbean.backend.cluster.dto.ClusterResponse;
import com.mrbean.backend.cluster.dto.CreateClusterRequest;
import com.mrbean.backend.cluster.entity.Cluster;
import com.mrbean.backend.cluster.entity.ClusterStatus;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

@Component
public class ClusterMapper {

    public Cluster toEntity(CreateClusterRequest request) {

        return Cluster.builder()
                .clusterId(request.getClusterId())
                .leaderUserId(request.getLeaderUserId())
                .memberCount(0)
                .averageSeverity(0.0)
                .maxSeverity(0)
                .centerLatitude(0.0)
                .centerLongitude(0.0)
                .status(ClusterStatus.ACTIVE)
                .lastSync(null)
                .createdAt(LocalDateTime.now())
                .updatedAt(LocalDateTime.now())
                .build();
    }

    public ClusterResponse toResponse(Cluster cluster) {

        return ClusterResponse.builder()
                .clusterId(cluster.getClusterId())
                .leaderUserId(cluster.getLeaderUserId())
                .memberCount(cluster.getMemberCount())
                .averageSeverity(cluster.getAverageSeverity())
                .maxSeverity(cluster.getMaxSeverity())
                .centerLatitude(cluster.getCenterLatitude())
                .centerLongitude(cluster.getCenterLongitude())
                .status(cluster.getStatus())
                .lastSync(cluster.getLastSync())
                .createdAt(cluster.getCreatedAt())
                .updatedAt(cluster.getUpdatedAt())
                .build();
    }
}