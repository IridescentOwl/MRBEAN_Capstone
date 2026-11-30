package com.mrbean.backend.rescuer.controller;

import com.mrbean.backend.common.response.ApiResponse;
import com.mrbean.backend.common.security.SecurityUtils;
import com.mrbean.backend.device.dto.DeviceLinkRequest;
import com.mrbean.backend.rescuer.dto.RescuerViews;
import com.mrbean.backend.rescuer.service.GrantService;
import com.mrbean.backend.rescuer.service.RescuerService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.security.GeneralSecurityException;
import java.util.List;

/**
 * RESCUER / ADMIN only (SecurityConfig, role checked in the database per request).
 * Survivors never see any of this: their phones only upload.
 */
@RestController
@RequestMapping("/api/rescuer")
@RequiredArgsConstructor
public class RescuerController {

    private final RescuerService rescuer;
    private final GrantService grants;

    @GetMapping("/survivors")
    public ApiResponse<List<RescuerViews.Survivor>> survivors(
            @RequestParam(value = "sosOnly", defaultValue = "false") boolean sosOnly) {
        return ApiResponse.success("Survivors fetched.", rescuer.survivors(sosOnly));
    }

    @GetMapping("/survivors/{sourceFingerprint}")
    public ApiResponse<RescuerViews.SurvivorDetail> survivor(@PathVariable String sourceFingerprint) {
        return ApiResponse.success("Survivor fetched.", rescuer.survivor(sourceFingerprint));
    }

    /** Every SOS, newest first. An SOS has no open/close; a new SOS is a new event. */
    @GetMapping("/sos")
    public ApiResponse<List<RescuerViews.Sos>> sos() {
        return ApiResponse.success("SOS fetched.", rescuer.sos());
    }

    @GetMapping("/heatmap")
    public ApiResponse<List<RescuerViews.HeatPoint>> heatmap() {
        return ApiResponse.success("Heatmap fetched.", rescuer.heatmap());
    }

    @GetMapping("/stats")
    public ApiResponse<RescuerViews.Stats> stats() {
        return ApiResponse.success("Stats fetched.", rescuer.stats());
    }

    /**
     * Offline-decryption grant for THIS rescuer's phone. Body = MeshApi.identity() of the phone.
     * Response "grant" is base64; decode and pass the bytes to MeshApi.importGrant.
     */
    @PostMapping("/grant")
    public ApiResponse<GrantService.IssuedGrant> grant(
            @Valid @RequestBody DeviceLinkRequest phone,
            HttpServletRequest request) throws GeneralSecurityException {
        return ApiResponse.success("Grant issued.", grants.issue(SecurityUtils.getCurrentUser().getUserId(), phone, request.getRemoteAddr()));
    }
}
