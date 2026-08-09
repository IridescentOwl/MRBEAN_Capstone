package com.mrbean.backend.dashboard.dto;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@Builder
public class SurvivorDashboardResponse {

    private String userId;

    private String fullName;

    private String role;

    private String clusterId;

    private Double latitude;

    private Double longitude;

    private int predictedSeverity;

    private LocalDateTime lastUpdated;

}