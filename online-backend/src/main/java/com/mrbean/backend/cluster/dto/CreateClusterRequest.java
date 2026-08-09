package com.mrbean.backend.cluster.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class CreateClusterRequest {

    @NotBlank(message = "Cluster ID is required.")
    private String clusterId;

    @NotBlank(message = "Leader User ID is required.")
    private String leaderUserId;

}