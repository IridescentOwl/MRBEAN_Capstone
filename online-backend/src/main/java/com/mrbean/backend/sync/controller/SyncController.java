package com.mrbean.backend.sync.controller;

import com.mrbean.backend.common.response.ApiResponse;
import com.mrbean.backend.sync.dto.SyncRequest;
import com.mrbean.backend.sync.dto.SyncResponse;
import com.mrbean.backend.sync.service.SyncService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/sync")
@RequiredArgsConstructor
public class SyncController {

    private final SyncService syncService;

    @PostMapping
    public ApiResponse<SyncResponse> synchronize(
            @Valid @RequestBody SyncRequest request
    ) {

        return ApiResponse.success(
                "Synchronization completed successfully.",
                syncService.synchronize(request)
        );
    }
}