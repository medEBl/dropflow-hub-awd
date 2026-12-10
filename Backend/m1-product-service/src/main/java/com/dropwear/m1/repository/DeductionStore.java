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

import com.dropwear.m1.domain.StockDeduction;

/** Verrou d'idempotence des déductions : une ligne (commande, produit, SKU) ne peut être déduite qu'une fois. */
@Repository
public class DeductionStore {

    private static final Logger log = LoggerFactory.getLogger(DeductionStore.class);

    public sealed interface Claim permits Acquired, Existing, InProgress {
    }

    public record Acquired() implements Claim {
    }

    /** Déduction déjà enregistrée (APPLIED : rejeu ; REVERSED : commande annulée). */
    public record Existing(StockDeduction deduction) implements Claim {
    }

    public record InProgress() implements Claim {
    }

    private final MongoTemplate mongo;

    public DeductionStore(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    public static String idFor(String productId, String sku, String orderId) {
        return "ded:" + productId + ":" + sku + ":" + orderId;
    }

    public Claim claim(StockDeduction pending, Duration lease) {
        Instant now = Instant.now();
        pending.setStatus(StockDeduction.Status.PENDING);
        pending.setCreatedAt(now);
        pending.setLeaseUntil(now.plus(lease));
        try {
            mongo.insert(pending);
            return new Acquired();
        } catch (DuplicateKeyException duplicate) {
            StockDeduction existing = mongo.findById(pending.getId(), StockDeduction.class);
            if (existing == null) {
                return new InProgress();
            }
            if (existing.getStatus() != StockDeduction.Status.PENDING) {
                return new Existing(existing);
            }
            Query expired = new Query(Criteria.where("_id").is(pending.getId())
                    .and("status").is(StockDeduction.Status.PENDING)
                    .and("leaseUntil").lt(now));
            StockDeduction taken = mongo.findAndModify(expired, new Update().set("leaseUntil", now.plus(lease)),
                    FindAndModifyOptions.options().returnNew(true), StockDeduction.class);
            if (taken != null) {
                log.warn("event=deduction_lease_taken_over deductionId={} reason=previous_attempt_lease_expired", pending.getId());
                return new Acquired();
            }
            return new InProgress();
        }
    }

    public void markApplied(String id, StockDeduction.Source source, String reservationId) {
        Update update = new Update()
                .set("status", StockDeduction.Status.APPLIED)
                .set("source", source)
                .set("reservationId", reservationId)
                .set("appliedAt", Instant.now());
        mongo.updateFirst(new Query(Criteria.where("_id").is(id)), update, StockDeduction.class);
    }

    /** Supprime une déduction PENDING (échec métier, ex. stock insuffisant) pour autoriser un nouvel essai. */
    public void abandon(String id) {
        mongo.remove(new Query(Criteria.where("_id").is(id).and("status").is(StockDeduction.Status.PENDING)), StockDeduction.class);
    }

    /** APPLIED -&gt; REVERSED atomique ; vrai si cet appel a gagné (un seul rejeu du réintégrer le stock). */
    public boolean markReversed(String id) {
        Query query = new Query(Criteria.where("_id").is(id).and("status").is(StockDeduction.Status.APPLIED));
        Update update = new Update().set("status", StockDeduction.Status.REVERSED).set("reversedAt", Instant.now());
        return mongo.updateFirst(query, update, StockDeduction.class).getModifiedCount() == 1;
    }
}
