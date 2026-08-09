package com.mrbean.backend.dashboard.controller;

import com.mrbean.backend.common.response.ApiResponse;
import com.mrbean.backend.dashboard.dto.ClusterDashboardResponse;
import com.mrbean.backend.dashboard.dto.ClusterSummaryResponse;
import com.mrbean.backend.dashboard.service.DashboardService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/dashboard")
@RequiredArgsConstructor
public class DashboardController {

    private final DashboardService dashboardService;

    /**
     * Returns summary of all active clusters.
     */
    @GetMapping("/clusters")
    public ApiResponse<List<ClusterSummaryResponse>> getAllClusters() {

        return ApiResponse.success(
                "Clusters fetched successfully.",
                dashboardService.getAllClusters()
        );
    }

    /**
     * Returns complete dashboard data for a cluster.
     * Includes:
     * 1. Cluster statistics
     * 2. All survivor locations
     * 3. Survivor severity
     * 4. Survivor names
     */
    @GetMapping("/clusters/{clusterId}")
    public ApiResponse<ClusterDashboardResponse> getClusterDashboard(
            @PathVariable String clusterId
    ) {

        return ApiResponse.success(
                "Cluster dashboard fetched successfully.",
                dashboardService.getClusterDashboard(clusterId)
        );
    }

}