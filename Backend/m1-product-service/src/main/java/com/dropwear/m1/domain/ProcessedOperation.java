package com.dropwear.m1.domain;

import java.time.Instant;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * Enregistrement persistant d'idempotence : événements RabbitMQ traités (clé {@code evt:<eventId>}) et requêtes REST
 * rejouables (clé {@code reserve:<merchantId>:<Idempotency-Key>}, {@code restock:...}).
 *
 * <p>Protocole : insertion « claim » PROCESSING (clé primaire unique = verrou) -&gt; traitement -&gt; DONE.
 * Si le traitement échoue, le claim est supprimé pour autoriser le rejeu.
 */
@Document(collection = "processed_operations")
@Getter
@Setter
@NoArgsConstructor
public class ProcessedOperation {

    public enum Kind { EVENT, REQUEST }

    public enum Status { PROCESSING, DONE }

    @Id
    private String key;

    private Kind kind;

    private Status status;

    /** Résultat rejouable (ex. identifiant de la réservation créée). */
    private String result;

    private Instant createdAt;

    /** Fin du bail du claim PROCESSING : au-delà, un autre traitement peut reprendre la main (crash du premier). */
    private Instant leaseUntil;

    private Instant completedAt;
}
