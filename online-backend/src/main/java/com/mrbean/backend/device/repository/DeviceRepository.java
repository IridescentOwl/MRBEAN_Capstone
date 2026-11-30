package com.mrbean.backend.device.repository;

import com.mrbean.backend.device.entity.Device;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface DeviceRepository extends MongoRepository<Device, String> {

    List<Device> findByUserId(String userId);

    List<Device> findBySourceFingerprintIn(Collection<String> sourceFingerprints);

    Optional<Device> findByUserIdAndDeviceFingerprint(String userId, String deviceFingerprint);
}
