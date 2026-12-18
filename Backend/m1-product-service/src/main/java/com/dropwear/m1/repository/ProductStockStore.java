package com.dropwear.m1.repository;

import java.time.Instant;
import java.util.Optional;

import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Repository;

import com.dropwear.m1.domain.Product;
import com.dropwear.m1.domain.ProductStatus;

/**
 * Modifications ATOMIQUES des compteurs de stock d'un SKU.
 *
 * <p>Chaque méthode est un unique {@code findAndModify} : le filtre ($elemMatch sur la variante) porte la condition
 * de stock et l'opérateur positionnel « $ » applique l'incrément à la variante trouvée. MongoDB garantit
 * l'atomicité au niveau du document : si deux requêtes se disputent la dernière unité, une seule reçoit un document,
 * l'autre reçoit {@code null} (-&gt; 409). Aucun « lire puis écrire » : pas de survente possible.
 *
 * <p>Invariant maintenu : {@code availableStock = physicalStock - reservedStock}.
 */
@Repository
public class ProductStockStore {

    private static final FindAndModifyOptions RETURN_NEW = FindAndModifyOptions.options().returnNew(true);

    private final MongoTemplate mongo;

    public ProductStockStore(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    /** Verrouille {@code qty} unités du stock partagé : available -qty, reserved +qty (si available &gt;= qty). */
    public Optional<Product> reserve(String productId, String sku, int qty) {
        Criteria variant = Criteria.where("sku").is(sku).and("active").is(true).and("availableStock").gte(qty);
        Query query = new Query(Criteria.where("_id").is(productId)
                .and("status").is(ProductStatus.ACTIVE)
                .and("variants").elemMatch(variant));
        Update update = new Update()
                .inc("variants.$.availableStock", -qty)
                .inc("variants.$.reservedStock", qty)
                .set("updatedAt", Instant.now());
        return Optional.ofNullable(mongo.findAndModify(query, update, RETURN_NEW, Product.class));
    }

    /** Libère {@code qty} unités réservées vers le stock partagé : reserved -qty, available +qty. */
    public Optional<Product> release(String productId, String sku, int qty) {
        Criteria variant = Criteria.where("sku").is(sku).and("reservedStock").gte(qty);
        Update update = new Update()
                .inc("variants.$.reservedStock", -qty)
                .inc("variants.$.availableStock", qty)
                .set("updatedAt", Instant.now());
        return apply(productId, variant, update);
    }

    /** Sortie définitive depuis une réservation : physical -qty, reserved -qty (available inchangé). */
    public Optional<Product> consumeReserved(String productId, String sku, int qty) {
        Criteria variant = Criteria.where("sku").is(sku).and("reservedStock").gte(qty).and("physicalStock").gte(qty);
        Update update = new Update()
                .inc("variants.$.physicalStock", -qty)
                .inc("variants.$.reservedStock", -qty)
                .set("updatedAt", Instant.now());
        return apply(productId, variant, update);
    }

    /** Sortie définitive depuis le stock partagé : physical -qty, available -qty (si available &gt;= qty). */
    public Optional<Product> deductAvailable(String productId, String sku, int qty) {
        Criteria variant = Criteria.where("sku").is(sku).and("availableStock").gte(qty);
        Update update = new Update()
                .inc("variants.$.physicalStock", -qty)
                .inc("variants.$.availableStock", -qty)
                .set("updatedAt", Instant.now());
        return apply(productId, variant, update);
    }

    /** Entrée de stock : physical +qty, available +qty. */
    public Optional<Product> addStock(String productId, String sku, int qty) {
        Criteria variant = Criteria.where("sku").is(sku);
        Update update = new Update()
                .inc("variants.$.physicalStock", qty)
                .inc("variants.$.availableStock", qty)
                .set("updatedAt", Instant.now());
        return apply(productId, variant, update);
    }

    /**
     * Fixe le stock physique à {@code newPhysical} seulement si il vaut encore {@code expectedPhysical}
     * (compare-and-set) et si le nouveau stock reste &gt;= au stock réservé.
     */
    public Optional<Product> compareAndSetPhysical(String productId, String sku, int expectedPhysical, int newPhysical) {
        int delta = newPhysical - expectedPhysical;
        Criteria variant = Criteria.where("sku").is(sku).and("physicalStock").is(expectedPhysical);
        if (delta < 0) {
            variant = variant.and("availableStock").gte(-delta);
        }
        Update update = new Update()
                .inc("variants.$.physicalStock", delta)
                .inc("variants.$.availableStock", delta)
                .set("updatedAt", Instant.now());
        return apply(productId, variant, update);
    }

    /**
     * Alerte « stock faible » sur transition : passe lowStockAlerted false -&gt; true seulement si le stock
     * partagé est toujours sous le seuil lu. Un seul appelant concurrent gagne ce passage (et publie l'alerte).
     */
    public boolean armLowStockFlag(String productId, String sku, int thresholdRead) {
        Criteria variant = Criteria.where("sku").is(sku)
                .and("lowStockAlerted").is(false)
                .and("lowStockThreshold").is(thresholdRead)
                .and("availableStock").lte(thresholdRead);
        return apply(productId, variant, new Update().set("variants.$.lowStockAlerted", true)).isPresent();
    }

    /** Réarme l'alerte quand le stock partagé repasse au-dessus du seuil. */
    public boolean disarmLowStockFlag(String productId, String sku, int thresholdRead) {
        Criteria variant = Criteria.where("sku").is(sku)
                .and("lowStockAlerted").is(true)
                .and("lowStockThreshold").is(thresholdRead)
                .and("availableStock").gt(thresholdRead);
        return apply(productId, variant, new Update().set("variants.$.lowStockAlerted", false)).isPresent();
    }

    /** Annule le drapeau si la publication RabbitMQ a échoué : la prochaine évaluation ré-émettra l'alerte. */
    public void resetLowStockFlag(String productId, String sku) {
        apply(productId, Criteria.where("sku").is(sku), new Update().set("variants.$.lowStockAlerted", false));
    }

    private Optional<Product> apply(String productId, Criteria variant, Update update) {
        Query query = new Query(Criteria.where("_id").is(productId).and("variants").elemMatch(variant));
        return Optional.ofNullable(mongo.findAndModify(query, update, RETURN_NEW, Product.class));
    }
}
