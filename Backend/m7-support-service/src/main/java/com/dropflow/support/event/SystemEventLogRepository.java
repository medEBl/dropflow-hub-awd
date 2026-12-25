package com.dropflow.support.event;

import org.springframework.data.mongodb.repository.MongoRepository;

public interface SystemEventLogRepository extends MongoRepository<SystemEventLog, String> {
}
