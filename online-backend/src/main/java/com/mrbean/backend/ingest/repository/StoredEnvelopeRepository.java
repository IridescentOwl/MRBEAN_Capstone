package com.mrbean.backend.ingest.repository;

import com.mrbean.backend.ingest.entity.StoredEnvelope;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;

public interface StoredEnvelopeRepository extends MongoRepository<StoredEnvelope, String> {

    List<StoredEnvelope> findByProjection(StoredEnvelope.Projection projection);

    long countByProjection(StoredEnvelope.Projection projection);
}
