package com.mrbean.backend.sync.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.List;

@Data
public class SyncRequest {

    @NotBlank
    private String clusterId;

    @NotNull
    private Long syncTimestamp;

    @NotBlank
    private String appVersion;

    @Valid
    @NotEmpty
    private List<SurvivorSyncDto> survivors;

}