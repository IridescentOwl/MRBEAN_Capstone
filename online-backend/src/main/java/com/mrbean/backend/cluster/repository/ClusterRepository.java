package com.mrbean.backend.cluster.repository;

import com.mrbean.backend.cluster.entity.Cluster;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface ClusterRepository
        extends MongoRepository<Cluster, String> {

}