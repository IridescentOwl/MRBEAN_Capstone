package com.mrbean.backend.sync.repository;

import com.mrbean.backend.sync.entity.SyncLog;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface SyncLogRepository
        extends MongoRepository<SyncLog, String> {
}