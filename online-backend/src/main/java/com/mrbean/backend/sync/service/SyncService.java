package com.mrbean.backend.sync.service;

import com.mrbean.backend.sync.dto.SyncRequest;
import com.mrbean.backend.sync.dto.SyncResponse;

public interface SyncService {

    SyncResponse synchronize(SyncRequest request);

}