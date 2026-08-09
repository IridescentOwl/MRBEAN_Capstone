package com.mrbean.backend.sync.service.impl;

import com.mrbean.backend.cluster.service.ClusterService;
import com.mrbean.backend.common.security.SecurityUtils;
import com.mrbean.backend.security.principal.CustomUserPrincipal;
import com.mrbean.backend.survivor.entity.Survivor;
import com.mrbean.backend.survivor.service.SurvivorService;
import com.mrbean.backend.sync.dto.SurvivorSyncDto;
import com.mrbean.backend.sync.dto.SyncRequest;
import com.mrbean.backend.sync.dto.SyncResponse;
import com.mrbean.backend.sync.entity.ProcessingStatus;
import com.mrbean.backend.sync.entity.SyncLog;
import com.mrbean.backend.sync.entity.SyncPayload;
import com.mrbean.backend.sync.repository.SyncLogRepository;
import com.mrbean.backend.sync.repository.SyncPayloadRepository;
import com.mrbean.backend.sync.service.SyncService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class SyncServiceImpl implements SyncService {

    private final SurvivorService survivorService;

    private final ClusterService clusterService;

    private final SyncPayloadRepository syncPayloadRepository;

    private final SyncLogRepository syncLogRepository;

    @Override
    public SyncResponse synchronize(SyncRequest request) {

        CustomUserPrincipal principal =
                SecurityUtils.getCurrentUser();

        SyncPayload payload = SyncPayload.builder()
                .clusterId(request.getClusterId())
                .leaderUserId(principal.getUserId())
                .receivedAt(LocalDateTime.now())
                .status(ProcessingStatus.PROCESSING)
                .payload(request)
                .build();

        // Save immediately so we know a sync request was received
        payload = syncPayloadRepository.save(payload);

        try {

            List<Survivor> survivors = new ArrayList<>();

            for (SurvivorSyncDto dto : request.getSurvivors()) {

                survivors.add(
                        survivorService.upsertSurvivor(
                                request.getClusterId(),
                                dto
                        )
                );
            }

            clusterService.refreshCluster(
                    request.getClusterId(),
                    principal.getUserId()
            );

            payload.setStatus(ProcessingStatus.SUCCESS);

            syncLogRepository.save(
                    SyncLog.builder()
                            .clusterId(request.getClusterId())
                            .leaderUserId(principal.getUserId())
                            .survivorCount(survivors.size())
                            .success(true)
                            .message("Synchronization completed successfully.")
                            .syncedAt(LocalDateTime.now())
                            .build()
            );

            return SyncResponse.builder()
                    .success(true)
                    .message("Synchronization completed successfully.")
                    .survivorCount(survivors.size())
                    .clusterId(request.getClusterId())
                    .build();

        } catch (Exception ex) {

            payload.setStatus(ProcessingStatus.FAILED);

            syncLogRepository.save(
                    SyncLog.builder()
                            .clusterId(request.getClusterId())
                            .leaderUserId(principal.getUserId())
                            .survivorCount(0)
                            .success(false)
                            .message(ex.getMessage())
                            .syncedAt(LocalDateTime.now())
                            .build()
            );

            throw ex;

        } finally {

            syncPayloadRepository.save(payload);

        }
    }
}