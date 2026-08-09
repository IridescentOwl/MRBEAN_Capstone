package com.mrbean.backend.dashboard.mapper;

import com.mrbean.backend.auth.entity.User;
import com.mrbean.backend.cluster.entity.Cluster;
import com.mrbean.backend.dashboard.dto.ClusterSummaryResponse;
import com.mrbean.backend.dashboard.dto.SurvivorDashboardResponse;
import com.mrbean.backend.survivor.entity.Survivor;
import org.springframework.stereotype.Component;

@Component
public class DashboardMapper {

    public ClusterSummaryResponse toClusterResponse(
            Cluster cluster
    ) {

        return ClusterSummaryResponse.builder()
                .clusterId(cluster.getClusterId())
                .memberCount(cluster.getMemberCount())
                .averageSeverity(cluster.getAverageSeverity())
                .maxSeverity(cluster.getMaxSeverity())
                .centerLatitude(cluster.getCenterLatitude())
                .centerLongitude(cluster.getCenterLongitude())
                .status(cluster.getStatus())
                .lastSync(cluster.getLastSync())
                .build();
    }

    public SurvivorDashboardResponse toSurvivorResponse(
            Survivor survivor,
            User user
    ) {

        return SurvivorDashboardResponse.builder()
                .userId(user.getId())
                .fullName(user.getFullname())
                .role(user.getRole().name())
                .clusterId(survivor.getClusterId())
                .latitude(survivor.getLatitude())
                .longitude(survivor.getLongitude())
                .predictedSeverity(survivor.getPredictedSeverity())
                .lastUpdated(survivor.getLastUpdated())
                .build();
    }

}