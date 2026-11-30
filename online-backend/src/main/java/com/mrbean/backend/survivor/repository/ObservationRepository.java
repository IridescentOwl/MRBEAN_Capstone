package com.mrbean.backend.survivor.repository;

import com.mrbean.backend.survivor.entity.Observation;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;

public interface ObservationRepository extends MongoRepository<Observation, String> {

    List<Observation> findBySourceFingerprintOrderBySequenceDesc(String sourceFingerprint, Pageable page);

    long countBySourceFingerprint(String sourceFingerprint);
}
