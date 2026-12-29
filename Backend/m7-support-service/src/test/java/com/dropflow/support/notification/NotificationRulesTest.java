package com.dropflow.support.notification;

import com.dropflow.support.event.EventLevel;
import com.dropflow.support.event.SystemEventLog;
import org.bson.Document;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/** The messages below use the real fields of each service: who is told, and with which words. */
class NotificationRulesTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', nullValues = "-", textBlock = """
            STOCK_LOW_ALERT         | {"supplierId":"sup_001","variantSku":"SAC","productId":"p1","remainingSharedStock":3} | SUPPLIER:sup_001=Stock faible : SAC, reste 3
            STOCK_LOW_ALERT         | {"supplierId":"sup_001","variantSku":"SAC","remainingSharedStock":0} | SUPPLIER:sup_001=Rupture de stock : SAC
            STOCK_LOW_ALERT         | {}                                             | -
            WEBHOOK_RECEIVED        | {}                                             | -
            WEBHOOK_SYNC_FAILED     | {}                                             | ROLE:ADMIN=Une commande de boutique n'a pas pu être importée
            EXTERNAL_ORDER_IMPORTED | {"totalAmount":89}                             | MERCHANT:mrc_007=Nouvelle commande de votre boutique : 89,00 TND;ROLE:AGENT=Nouvelle commande à confirmer
            ORDER_CONFIRMED         | {}                                             | MERCHANT:mrc_007=Commande #7 confirmée par le client;ROLE:LOGISTICS=Commande #7 à préparer
            ORDER_CANCELLED         | {"reason":"Client absent"}                     | MERCHANT:mrc_007=Commande #7 annulée : Client absent
            PARCEL_DELIVERED        | {}                                             | MERCHANT:mrc_007=Commande #7 livrée
            SHIPMENT_STATUS_UPDATED | {"status":"IN_TRANSIT"}                        | -
            SHIPMENT_STATUS_UPDATED | {"status":"FAILED","reason":"Client absent"}   | ROLE:ADMIN=Livraison échouée, commande #7 : Client absent
            PROFIT_CREDITED         | {"netProfitAdded":39.6}                        | MERCHANT:mrc_007=39,60 TND ajoutés à votre solde, commande #7
            EXCHANGE_LOGGED         | {"exchangeId":3,"status":"PENDING_VERIFICATION"} | ROLE:LOGISTICS=Échange #3 : article à contrôler
            EXCHANGE_LOGGED         | {"exchangeId":3,"status":"INSPECTED"}          | ROLE:ADMIN=Échange #3 : décision à prendre
            EXCHANGE_LOGGED         | {"exchangeId":3,"status":"APPROVED"}           | MERCHANT:mrc_007=Échange #3 accepté
            EXCHANGE_LOGGED         | {"exchangeId":3,"status":"REJECTED","reason":"Abîmé"} | MERCHANT:mrc_007=Échange #3 refusé : Abîmé
            EXCHANGE_LOGGED         | {"exchangeId":3,"status":"CANCELLED"}          | -
            EXCHANGE_LOGGED         | {}                                             | -
            """)
    void eachEventTellsTheRightPeople(String type, String payload, String expected) {
        SystemEventLog event = SystemEventLog.builder().id("e1").eventType(type).level(EventLevel.INFO)
                .orderId("7").payload(Document.parse(payload)).build();

        String drafts = NotificationRules.of(event, "mrc_007").stream()
                .map(draft -> draft.recipient() + "=" + draft.message()).collect(Collectors.joining(";"));

        assertThat(drafts).isEqualTo(expected == null ? "" : expected);
    }
}
