package com.mrbean.backend.sync.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class SurvivorSyncDto {

    @NotBlank
    private String userId;

    @NotNull
    private Double latitude;

    @NotNull
    private Double longitude;

    @NotNull
    @Min(0)
    @Max(10)
    private Integer predictedSeverity;

    @NotNull
    private Long lastUpdatedTimestamp;

}