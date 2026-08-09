package com.mrbean.backend.sync.entity;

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
@Document(collection = "sync_logs")
public class SyncLog {

    @Id
    private String id;

    private String clusterId;

    private String leaderUserId;

    private int survivorCount;

    private boolean success;

    private String message;

    private LocalDateTime syncedAt;

}