package com.dropflow.m2.service;

import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.dropflow.m2.domain.IntegrationLog;
import com.dropflow.m2.domain.LogType;
import com.dropflow.m2.repository.IntegrationLogRepository;

@Service
public class IntegrationLogService {

    private final IntegrationLogRepository repository;

    public IntegrationLogService(IntegrationLogRepository repository) {
        this.repository = repository;
    }

    /** Transaction séparée : la trace reste même si le traitement appelant échoue (ex. signature refusée). */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void log(UUID shopId, UUID rawOrderId, LogType type, String message) {
        repository.save(new IntegrationLog(shopId, rawOrderId, type, message));
    }
}
