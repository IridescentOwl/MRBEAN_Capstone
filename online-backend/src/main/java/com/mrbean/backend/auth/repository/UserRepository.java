package com.mrbean.backend.auth.repository;

import com.mrbean.backend.auth.entity.Role;
import com.mrbean.backend.auth.entity.User;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface UserRepository extends MongoRepository<User, String> {

    Optional<User> findByEmail(String email);

    Optional<User> findByPhoneNumber(String phoneNumber);

    boolean existsByEmail(String email);

    boolean existsByPhoneNumber(String phoneNumber);

    boolean existsByRole(Role role);

    List<User> findByIdIn(Collection<String> ids);
}
