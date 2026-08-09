package com.mrbean.backend.sync.entity;

import com.mrbean.backend.sync.dto.SyncRequest;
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
@Document(collection = "sync_payloads")
public class SyncPayload {

    @Id
    private String id;

    private String clusterId;

    private String leaderUserId;

    private LocalDateTime receivedAt;

    private ProcessingStatus status;

    /**
     * Complete request received from offline backend.
     */
    private SyncRequest payload;

}