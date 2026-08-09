package com.mrbean.backend.sync.dto;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class SyncResponse {

    private boolean success;

    private String message;

    private int survivorCount;

    private String clusterId;

}