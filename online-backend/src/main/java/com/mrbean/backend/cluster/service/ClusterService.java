package com.mrbean.backend.cluster.service;

import com.mrbean.backend.survivor.entity.Survivor;
import com.mrbean.backend.cluster.entity.Cluster;

import java.util.List;

public interface ClusterService {

    Cluster refreshCluster(

            String clusterId,

            String leaderUserId

    );

    Cluster getCluster(String clusterId);

    List<Cluster> getAllClusters();

}