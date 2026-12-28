package com.dropwear.m1.repository;

import java.time.Duration;
import java.time.Instant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Repository;

import com.dropwear.m1.domain.ProcessedOperation;

/**
 * Verrou d'idempotence persistant (événements RabbitMQ et requêtes REST rejouables).
 * La clé primaire unique MongoDB sert de verrou : deux traitements simultanés du même eventId ne peuvent pas
 * tous deux obtenir le claim.
 */
@Repository
public class IdempotencyStore {

    private static final Logger log = LoggerFactory.getLogger(IdempotencyStore.class);

    public sealed interface Claim permits Acquired, Completed, InProgress {
    }

    /** Ce traitement est le premier : il doit exécuter l'opération puis appeler {@link #complete}. */
    public record Acquired() implements Claim {
    }

    /** Déjà exécuté avec succès ; {@code result} est le résultat mémorisé (peut être null). */
    public record Completed(String result) implements Claim {
    }

    /** Un autre traitement détient un bail non expiré sur cette clé. */
    public record InProgress() implements Claim {
    }

    private final MongoTemplate mongo;

    public IdempotencyStore(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    public Claim claim(String key, ProcessedOperation.Kind kind, Duration lease) {
        return claim(key, kind, lease, 0);
    }

    private Claim claim(String key, ProcessedOperation.Kind kind, Duration lease, int attempt) {
        Instant now = Instant.now();
        ProcessedOperation op = new ProcessedOperation();
        op.setKey(key);
        op.setKind(kind);
        op.setStatus(ProcessedOperation.Status.PROCESSING);
        op.setCreatedAt(now);
        op.setLeaseUntil(now.plus(lease));
        try {
            mongo.insert(op);
            return new Acquired();
        } catch (DuplicateKeyException duplicate) {
            ProcessedOperation existing = mongo.findById(key, ProcessedOperation.class);
            if (existing == null) {
                // supprimé entre-temps (abandon d'un autre traitement) : on retente une fois
                return attempt < 2 ? claim(key, kind, lease, attempt + 1) : new InProgress();
            }
            if (existing.getStatus() == ProcessedOperation.Status.DONE) {
                return new Completed(existing.getResult());
            }
            Query expired = new Query(Criteria.where("_id").is(key)
                    .and("status").is(ProcessedOperation.Status.PROCESSING)
                    .and("leaseUntil").lt(now));
            Update takeover = new Update().set("leaseUntil", now.plus(lease));
            ProcessedOperation taken = mongo.findAndModify(expired, takeover, FindAndModifyOptions.options().returnNew(true),
                    ProcessedOperation.class);
            if (taken != null) {
                log.warn("event=idempotency_lease_taken_over key={} reason=previous_attempt_lease_expired", key);
                return new Acquired();
            }
            return new InProgress();
        }
    }

    public void complete(String key, String result) {
        Update update = new Update()
                .set("status", ProcessedOperation.Status.DONE)
                .set("result", result)
                .set("completedAt", Instant.now());
        mongo.updateFirst(new Query(Criteria.where("_id").is(key)), update, ProcessedOperation.class);
    }

    /** Supprime un claim PROCESSING (traitement échoué) pour autoriser un rejeu ultérieur. */
    public void abandon(String key) {
        Query query = new Query(Criteria.where("_id").is(key).and("status").is(ProcessedOperation.Status.PROCESSING));
        mongo.remove(query, ProcessedOperation.class);
    }

    public boolean isCompleted(String key) {
        ProcessedOperation op = mongo.findById(key, ProcessedOperation.class);
        return op != null && op.getStatus() == ProcessedOperation.Status.DONE;
    }
}
