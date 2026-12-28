package com.dropflow.support.event;

import com.dropflow.support.event.dto.EventPage;
import com.dropflow.support.event.dto.EventResponse;
import com.dropflow.support.event.dto.EventStats;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.aggregation.Aggregation;
import org.springframework.data.mongodb.core.aggregation.ConditionalOperators;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

import static org.springframework.data.mongodb.core.aggregation.Aggregation.group;
import static org.springframework.data.mongodb.core.aggregation.Aggregation.newAggregation;
import static org.springframework.data.mongodb.core.aggregation.Aggregation.project;

/** Reads the event log: filtered list and figures per microservice. */
@Service
@RequiredArgsConstructor
public class EventLogService {

    private final MongoTemplate mongo;

    /** Newest first; a null filter is ignored. */
    public EventPage search(EventSource source, String type, EventLevel level, String orderId, String merchantId,
                            int page, int size) {
        Query query = new Query();
        filter(query, "source", source);
        filter(query, "eventType", type);
        filter(query, "level", level);
        filter(query, "orderId", orderId);
        filter(query, "merchantId", merchantId);

        long total = mongo.count(query, SystemEventLog.class);
        query.with(Sort.by(Sort.Direction.DESC, "occurredAt", "_id")).skip((long) page * size).limit(size);
        List<EventResponse> items = mongo.find(query, SystemEventLog.class).stream().map(EventResponse::from).toList();
        return new EventPage(items, page, size, total);
    }

    private static void filter(Query query, String field, Object value) {
        if (value != null && !value.toString().isBlank()) {
            query.addCriteria(Criteria.where(field).is(value));
        }
    }

    /** Always one line per microservice, even with 0 event: a silent service is visible too. */
    public EventStats stats() {
        Aggregation perSourceAndType = newAggregation(
                group("source", "eventType")
                        .count().as("count")
                        .sum(ConditionalOperators.when(Criteria.where("level").is(EventLevel.WARNING.name())).then(1).otherwise(0))
                                .as("warnings")
                        .max("occurredAt").as("lastEventAt"),
                // MongoDB puts the grouped fields inside _id: bring them back to the top
                project("count", "warnings", "lastEventAt")
                        .and("_id.source").as("source")
                        .and("_id.eventType").as("eventType"));
        List<Row> rows = mongo.aggregate(perSourceAndType, SystemEventLog.class, Row.class).getMappedResults();

        List<EventStats.ServiceStats> services = Arrays.stream(EventSource.values())
                .map(source -> of(source, rows.stream().filter(row -> row.source() == source).toList()))
                .toList();
        return new EventStats(
                services.stream().mapToLong(EventStats.ServiceStats::total).sum(),
                services.stream().mapToLong(EventStats.ServiceStats::warnings).sum(),
                services);
    }

    private static EventStats.ServiceStats of(EventSource source, List<Row> rows) {
        return new EventStats.ServiceStats(source,
                rows.stream().mapToLong(Row::count).sum(),
                rows.stream().mapToLong(Row::warnings).sum(),
                rows.stream().map(Row::lastEventAt).filter(Objects::nonNull).max(Comparator.naturalOrder()).orElse(null),
                rows.stream()
                        .sorted(Comparator.comparingLong(Row::count).reversed().thenComparing(Row::eventType))
                        .map(row -> new EventStats.TypeCount(row.eventType(), row.count()))
                        .toList());
    }

    /** One line of the aggregation. */
    record Row(EventSource source, String eventType, long count, long warnings, Instant lastEventAt) {
    }
}
