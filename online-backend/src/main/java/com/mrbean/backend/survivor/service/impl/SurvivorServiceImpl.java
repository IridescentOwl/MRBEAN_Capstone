package com.mrbean.backend.survivor.service.impl;

import com.mrbean.backend.survivor.entity.Survivor;
import com.mrbean.backend.survivor.repository.SurvivorRepository;
import com.mrbean.backend.survivor.service.SurvivorService;
import com.mrbean.backend.sync.dto.SurvivorSyncDto;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

@Service
@RequiredArgsConstructor
public class SurvivorServiceImpl implements SurvivorService {

    private final SurvivorRepository survivorRepository;

    @Override
    public Survivor upsertSurvivor(
            String clusterId,
            SurvivorSyncDto dto
    ) {

        Survivor survivor = survivorRepository
                .findByUserId(dto.getUserId())
                .orElseGet(Survivor::new);

        if (survivor.getCreatedAt() == null) {
            survivor.setCreatedAt(LocalDateTime.now());
        }

        survivor.setUserId(dto.getUserId());
        survivor.setClusterId(clusterId);

        LocalDateTime incomingTime =
                Instant.ofEpochMilli(
                                dto.getLastUpdatedTimestamp()
                        )
                        .atZone(ZoneId.systemDefault())
                        .toLocalDateTime();

        /*
         * Ignore stale updates.
         */
        if (survivor.getLastUpdated() != null &&
                survivor.getLastUpdated().isAfter(incomingTime)) {

            return survivor;
        }

        survivor.setLatitude(dto.getLatitude());

        survivor.setLongitude(dto.getLongitude());

        survivor.setPredictedSeverity(dto.getPredictedSeverity());

        survivor.setLastUpdated(incomingTime);

        survivor.setUpdatedAt(LocalDateTime.now());

        return survivorRepository.save(survivor);
    }

//    @Override
//    public List<Survivor> getClusterSurvivors(
//            String clusterId
//    ) {
//        return survivorRepository.findByClusterId(clusterId);
//    }

    @Override
    public long getClusterMemberCount(
            String clusterId
    ) {
        return survivorRepository.countByClusterId(clusterId);
    }



    @Override
    public List<Survivor> getSurvivorsByCluster(
            String clusterId
    ) {
        return survivorRepository.findByClusterId(clusterId);
    }

    @Override
    public void deleteClusterSurvivors(
            String clusterId
    ) {
        survivorRepository.deleteByClusterId(clusterId);
    }
}