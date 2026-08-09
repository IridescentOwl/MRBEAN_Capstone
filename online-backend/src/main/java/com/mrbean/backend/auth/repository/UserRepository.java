package com.mrbean.backend.auth.repository;

import com.mrbean.backend.auth.entity.User;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

public interface UserRepository extends MongoRepository<User, String> {

    Optional<User> findByEmail(String email);

//    Optional<User> findById(String id);

    boolean existsByEmail(String email);

    List<User> findByIdIn(List<String> ids);

}