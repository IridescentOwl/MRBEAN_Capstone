package com.mrbean.backend.cluster.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "clusters")
public class Cluster {

    @Id
    private String clusterId;

    private String leaderUserId;

    private Integer memberCount;

    private Double averageSeverity;

    private Integer maxSeverity;

    private Double centerLatitude;

    private Double centerLongitude;

    private ClusterStatus status;

    private LocalDateTime lastSync;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;

}