package com.dropflow.support.event.dto;

import com.dropflow.support.event.EventSource;

import java.time.Instant;
import java.util.List;

/** Figures of the event log, per microservice. */
public record EventStats(long total, long warnings, List<ServiceStats> services) {

    /** {@code lastEventAt} is null when the service has not sent anything yet. */
    public record ServiceStats(EventSource source, long total, long warnings, Instant lastEventAt, List<TypeCount> types) {
    }

    public record TypeCount(String eventType, long count) {
    }
}
