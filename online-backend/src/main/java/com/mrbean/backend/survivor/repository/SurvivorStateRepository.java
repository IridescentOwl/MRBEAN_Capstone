package com.mrbean.backend.survivor.repository;

import com.mrbean.backend.survivor.entity.SurvivorState;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface SurvivorStateRepository extends MongoRepository<SurvivorState, String> {
}
