package com.mrbean.backend.rescuer.repository;

import com.mrbean.backend.rescuer.entity.GrantRecord;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;

public interface GrantRecordRepository extends MongoRepository<GrantRecord, String> {

    List<GrantRecord> findByUserId(String userId);
}
