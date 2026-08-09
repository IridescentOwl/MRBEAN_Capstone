package com.mrbean.backend.dashboard.dto;

import lombok.Builder;
import lombok.Data;

import java.util.List;

@Data
@Builder
public class ClusterDashboardResponse {

    private ClusterSummaryResponse cluster;

    private List<SurvivorDashboardResponse> survivors;

}