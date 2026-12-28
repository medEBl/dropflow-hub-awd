package com.dropwear.m1.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import com.mongodb.client.result.UpdateResult;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Repository;

import com.dropwear.m1.domain.ReservationStatus;
import com.dropwear.m1.domain.StockReservation;

/**
 * Transitions ATOMIQUES du cycle de vie d'une réservation.
 *
 * <ul>
 *   <li>{@link #consume} : décrémente {@code remainingQty} seulement si la réservation est ACTIVE, non expirée et
 *       assez grosse ;</li>
 *   <li>{@link #close} : bascule ACTIVE -&gt; CANCELLED/EXPIRED. Une seule transition gagne : une réservation déjà
 *       consommée, annulée ou expirée ne peut pas être libérée une seconde fois ;</li>
 *   <li>{@link #claimRemaining} : compare-and-set qui « réclame » la quantité restante d'une réservation fermée.
 *       Seul le gagnant restitue la quantité au stock partagé (jamais de double libération).</li>
 * </ul>
 */
@Repository
public class ReservationStore {

    private static final FindAndModifyOptions RETURN_NEW = FindAndModifyOptions.options().returnNew(true);
    private static final FindAndModifyOptions RETURN_OLD = FindAndModifyOptions.options().returnNew(false);

    private final MongoTemplate mongo;

    public ReservationStore(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    public StockReservation insert(StockReservation reservation) {
        return mongo.insert(reservation);
    }

    public Optional<StockReservation> findById(String id) {
        return Optional.ofNullable(mongo.findById(id, StockReservation.class));
    }

    /** Consomme {@code qty} unités du quota (commande confirmée). {@code merchantId} null = pas de contrôle du marchand. */
    public Optional<StockReservation> consume(String reservationId, String productId, String sku,
                                              String merchantId, int qty, Instant now) {
        Criteria criteria = Criteria.where("_id").is(reservationId)
                .and("productId").is(productId)
                .and("variantSku").is(sku)
                .and("status").is(ReservationStatus.ACTIVE)
                .and("expiresAt").gt(now)
                .and("remainingQty").gte(qty);
        if (merchantId != null) {
            criteria = criteria.and("merchantId").is(merchantId);
        }
        Update update = new Update().inc("remainingQty", -qty).inc("consumedQty", qty).set("updatedAt", now);
        return Optional.ofNullable(mongo.findAndModify(new Query(criteria), update, RETURN_NEW, StockReservation.class));
    }

    /** Compensation de {@link #consume} si l'étape de stock échoue (état incohérent inattendu). */
    public void unconsume(String reservationId, int qty) {
        Update update = new Update().inc("remainingQty", qty).inc("consumedQty", -qty).set("updatedAt", Instant.now());
        mongo.updateFirst(new Query(Criteria.where("_id").is(reservationId)), update, StockReservation.class);
    }

    /** ACTIVE -&gt; CONSUMED quand tout le quota a été consommé. */
    public boolean markConsumedIfEmpty(String reservationId, Instant now) {
        Query query = new Query(Criteria.where("_id").is(reservationId)
                .and("status").is(ReservationStatus.ACTIVE).and("remainingQty").is(0));
        Update update = new Update().set("status", ReservationStatus.CONSUMED).set("closedAt", now).set("updatedAt", now);
        return mongo.updateFirst(query, update, StockReservation.class).getModifiedCount() == 1;
    }

    /**
     * Ferme une réservation ACTIVE (CANCELLED ou EXPIRED). Retourne l'état AVANT fermeture si cet appel a gagné
     * la transition, vide sinon (déjà consommée / annulée / expirée, ou pas encore expirée si {@code onlyIfExpired}).
     */
    public Optional<StockReservation> close(String reservationId, ReservationStatus target, Instant now, boolean onlyIfExpired) {
        Criteria criteria = Criteria.where("_id").is(reservationId).and("status").is(ReservationStatus.ACTIVE);
        if (onlyIfExpired) {
            criteria = criteria.and("expiresAt").lte(now);
        }
        Update update = new Update().set("status", target).set("closedAt", now).set("updatedAt", now);
        return Optional.ofNullable(mongo.findAndModify(new Query(criteria), update, RETURN_OLD, StockReservation.class));
    }

    /**
     * Une réservation dont tout le quota avait déjà été consommé quand une annulation / expiration concurrente l'a fermée
     * n'a rien à libérer : elle est (ré)étiquetée CONSUMED, pour que son statut reflète ce qui s'est réellement passé.
     */
    public boolean relabelConsumed(String reservationId, Instant now) {
        Query query = new Query(Criteria.where("_id").is(reservationId)
                .and("status").in(ReservationStatus.CANCELLED, ReservationStatus.EXPIRED)
                .and("remainingQty").is(0).and("releasedQty").is(0).and("consumedQty").gt(0));
        Update update = new Update().set("status", ReservationStatus.CONSUMED).set("updatedAt", now);
        return mongo.updateFirst(query, update, StockReservation.class).getModifiedCount() == 1;
    }

    /**
     * Réclame atomiquement la quantité restante d'une réservation fermée (CANCELLED/EXPIRED) :
     * remainingQty -&gt; 0, releasedQty += remaining. Retourne la quantité réclamée (0 si rien ou course perdue).
     * L'appelant doit ensuite restituer exactement cette quantité au stock partagé.
     */
    public int claimRemaining(String reservationId) {
        StockReservation current = mongo.findById(reservationId, StockReservation.class);
        if (current == null || current.getStatus() == ReservationStatus.ACTIVE || current.getRemainingQty() <= 0) {
            return 0;
        }
        int remaining = current.getRemainingQty();
        Query query = new Query(Criteria.where("_id").is(reservationId)
                .and("status").in(ReservationStatus.CANCELLED, ReservationStatus.EXPIRED)
                .and("remainingQty").is(remaining));
        Update update = new Update().set("remainingQty", 0).inc("releasedQty", remaining).set("updatedAt", Instant.now());
        UpdateResult result = mongo.updateFirst(query, update, StockReservation.class);
        return result.getModifiedCount() == 1 ? remaining : 0;
    }

    /** Identifiants des réservations ACTIVE dont expiresAt est dépassé. */
    public List<String> findExpiredIds(Instant now, int limit) {
        Query query = new Query(Criteria.where("status").is(ReservationStatus.ACTIVE).and("expiresAt").lte(now))
                .with(Sort.by("expiresAt")).limit(limit);
        query.fields().include("_id");
        return mongo.find(query, StockReservation.class).stream().map(StockReservation::getId).toList();
    }

    /** Réservations fermées dont la restitution du stock a été interrompue (remainingQty &gt; 0 sur un statut terminal). */
    public List<String> findIncompleteReleaseIds(Instant closedBefore, int limit) {
        Query query = new Query(Criteria.where("status").in(ReservationStatus.CANCELLED, ReservationStatus.EXPIRED)
                .and("remainingQty").gt(0)
                .and("closedAt").lt(closedBefore)).limit(limit);
        query.fields().include("_id");
        return mongo.find(query, StockReservation.class).stream().map(StockReservation::getId).toList();
    }
}
