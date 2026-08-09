package com.mrbean.backend.survivor.repository;

import com.mrbean.backend.survivor.entity.Survivor;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

public interface SurvivorRepository
        extends MongoRepository<Survivor, String> {

    Optional<Survivor> findByUserId(String userId);

    List<Survivor> findByClusterId(String clusterId);

    long countByClusterId(String clusterId);

    void deleteByClusterId(String clusterId);

}