package com.mrbean.backend.dashboard.service.impl;

import com.mrbean.backend.auth.entity.User;
import com.mrbean.backend.auth.repository.UserRepository;
import com.mrbean.backend.cluster.entity.Cluster;
import com.mrbean.backend.cluster.repository.ClusterRepository;
import com.mrbean.backend.common.exception.ResourceNotFoundException;
import com.mrbean.backend.dashboard.dto.ClusterDashboardResponse;
import com.mrbean.backend.dashboard.dto.ClusterSummaryResponse;
import com.mrbean.backend.dashboard.dto.SurvivorDashboardResponse;
import com.mrbean.backend.dashboard.mapper.DashboardMapper;
import com.mrbean.backend.dashboard.service.DashboardService;
import com.mrbean.backend.survivor.entity.Survivor;
import com.mrbean.backend.survivor.repository.SurvivorRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Comparator;
import java.util.Map;
import java.util.stream.Collectors;
@Service
@RequiredArgsConstructor
public class DashboardServiceImpl implements DashboardService {

    private final ClusterRepository clusterRepository;

    private final SurvivorRepository survivorRepository;

    private final UserRepository userRepository;

    private final DashboardMapper dashboardMapper;

    @Override
    public List<ClusterSummaryResponse> getAllClusters() {

        return clusterRepository.findAll()
                .stream()
                .map(dashboardMapper::toClusterResponse)
                .toList();
    }

    @Override
    public ClusterDashboardResponse getClusterDashboard(
            String clusterId
    ) {

        Cluster cluster = clusterRepository.findById(clusterId)
                .orElseThrow(() ->
                        new ResourceNotFoundException(
                                "Cluster not found."
                        ));

        List<Survivor> survivors =
                survivorRepository.findByClusterId(clusterId);

        List<String> userIds = survivors.stream()
                .map(Survivor::getUserId)
                .toList();

        List<User> users =
                userRepository.findByIdIn(userIds);

        Map<String, User> userMap =
                users.stream()
                        .collect(Collectors.toMap(
                                User::getId,
                                user -> user
                        ));

        List<SurvivorDashboardResponse> survivorResponses =
                survivors.stream()
                        .map(survivor ->
                                dashboardMapper.toSurvivorResponse(
                                        survivor,
                                        userMap.get(survivor.getUserId())
                                ))
                        .sorted(
                                Comparator.comparingInt(
                                        SurvivorDashboardResponse::getPredictedSeverity
                                ).reversed()
                        )
                        .toList();

        return ClusterDashboardResponse.builder()
                .cluster(
                        dashboardMapper.toClusterResponse(cluster)
                )
                .survivors(survivorResponses)
                .build();
    }

    @Override
    public List<SurvivorDashboardResponse> getClusterSurvivors(
            String clusterId
    ) {

        List<Survivor> survivors =
                survivorRepository.findByClusterId(clusterId);

        List<SurvivorDashboardResponse> response =
                new ArrayList<>();

        for (Survivor survivor : survivors) {

            User user = userRepository.findById(
                    survivor.getUserId()
            ).orElseThrow(() ->
                    new ResourceNotFoundException(
                            "User not found."
                    ));

            response.add(
                    dashboardMapper.toSurvivorResponse(
                            survivor,
                            user
                    )
            );
        }

        return response;
    }
}