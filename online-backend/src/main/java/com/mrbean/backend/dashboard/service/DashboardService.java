package com.mrbean.backend.dashboard.service;

import com.mrbean.backend.dashboard.dto.ClusterDashboardResponse;
import com.mrbean.backend.dashboard.dto.ClusterSummaryResponse;
import com.mrbean.backend.dashboard.dto.SurvivorDashboardResponse;

import java.util.List;

public interface DashboardService {

    List<ClusterSummaryResponse> getAllClusters();

    ClusterDashboardResponse getClusterDashboard(
            String clusterId
    );

    List<SurvivorDashboardResponse> getClusterSurvivors(
            String clusterId
    );

}