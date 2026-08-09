package com.mrbean.backend.cluster.service.impl;

import com.mrbean.backend.cluster.entity.Cluster;
import com.mrbean.backend.cluster.entity.ClusterStatus;
import com.mrbean.backend.cluster.repository.ClusterRepository;
import com.mrbean.backend.cluster.service.ClusterService;
import com.mrbean.backend.common.exception.ResourceNotFoundException;
import com.mrbean.backend.survivor.entity.Survivor;
import com.mrbean.backend.survivor.repository.SurvivorRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class ClusterServiceImpl implements ClusterService {

    private final ClusterRepository clusterRepository;
    private final SurvivorRepository survivorRepository;
    @Override
    public Cluster refreshCluster(
            String clusterId,
            String leaderUserId
    ) {
        List<Survivor> survivors =
                survivorRepository.findByClusterId(clusterId);
        Cluster cluster = clusterRepository
                .findById(clusterId)
                .orElseGet(Cluster::new);

        if (cluster.getCreatedAt() == null) {
            cluster.setCreatedAt(LocalDateTime.now());
            cluster.setClusterId(clusterId);
        }

        cluster.setLeaderUserId(leaderUserId);

        int members = survivors.size();

        int maxSeverity = 0;

        double totalSeverity = 0;

        double totalLatitude = 0;

        double totalLongitude = 0;

        for (Survivor survivor : survivors) {

            totalSeverity += survivor.getPredictedSeverity();

            maxSeverity = Math.max(
                    maxSeverity,
                    survivor.getPredictedSeverity()
            );

            totalLatitude += survivor.getLatitude();

            totalLongitude += survivor.getLongitude();
        }

        cluster.setMemberCount(members);

        cluster.setAverageSeverity(
                members == 0 ? 0 : totalSeverity / members
        );

        cluster.setMaxSeverity(maxSeverity);

        cluster.setCenterLatitude(
                members == 0 ? 0 : totalLatitude / members
        );

        cluster.setCenterLongitude(
                members == 0 ? 0 : totalLongitude / members
        );

        cluster.setStatus(ClusterStatus.ACTIVE);

        cluster.setLastSync(LocalDateTime.now());

        cluster.setUpdatedAt(LocalDateTime.now());

        return clusterRepository.save(cluster);
    }

    @Override
    public Cluster getCluster(String clusterId) {

        return clusterRepository.findById(clusterId)
                .orElseThrow(() ->
                        new ResourceNotFoundException(
                                "Cluster not found."
                        ));
    }

    @Override
    public List<Cluster> getAllClusters() {

        return clusterRepository.findAll();
    }
}