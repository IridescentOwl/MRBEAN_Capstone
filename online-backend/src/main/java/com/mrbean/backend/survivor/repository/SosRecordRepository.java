package com.mrbean.backend.survivor.repository;

import com.mrbean.backend.survivor.entity.SosRecord;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;

public interface SosRecordRepository extends MongoRepository<SosRecord, String> {

    List<SosRecord> findBySourceFingerprint(String sourceFingerprint);
}
