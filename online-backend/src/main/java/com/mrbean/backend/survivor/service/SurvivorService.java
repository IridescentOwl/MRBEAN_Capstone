package com.mrbean.backend.survivor.service;

import com.mrbean.backend.survivor.entity.Survivor;
import com.mrbean.backend.sync.dto.SurvivorSyncDto;

import java.util.List;

public interface SurvivorService {

    Survivor upsertSurvivor(
            String clusterId,
            SurvivorSyncDto dto
    );

    List<Survivor> getSurvivorsByCluster(
            String clusterId
    );

    long getClusterMemberCount(
            String clusterId
    );

    void deleteClusterSurvivors(
            String clusterId
    );
}