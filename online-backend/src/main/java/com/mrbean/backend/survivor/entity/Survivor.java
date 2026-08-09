package com.mrbean.backend.survivor.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "survivors")
public class Survivor {

    @Id
    private String id;

    @Indexed(unique = true)
    private String userId;

    @Indexed
    private String clusterId;

    private Double latitude;

    private Double longitude;

    private int predictedSeverity;

    private LocalDateTime lastUpdated;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;

}