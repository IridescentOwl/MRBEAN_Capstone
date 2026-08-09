package com.mrbean.backend.sync.repository;

import com.mrbean.backend.sync.entity.SyncPayload;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface SyncPayloadRepository
        extends MongoRepository<SyncPayload, String> {
}