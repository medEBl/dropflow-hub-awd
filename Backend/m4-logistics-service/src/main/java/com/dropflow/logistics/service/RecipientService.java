package com.dropflow.logistics.service;

import com.dropflow.logistics.client.OrderClient;
import com.dropflow.logistics.client.dto.OrderView;
import com.dropflow.logistics.dto.ItemResponse;
import com.dropflow.logistics.dto.RecipientResponse;
import com.dropflow.logistics.dto.ShipmentResponse;
import com.dropflow.logistics.exception.InvalidStateException;
import com.dropflow.logistics.exception.ResourceNotFoundException;
import com.dropflow.logistics.exception.ServiceUnavailableException;
import org.springframework.stereotype.Service;

import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * À qui livrer : ORDER_CONFIRMED ne contient ni le nom, ni l'adresse du client. M4 les lit chez M3 par OpenFeign.
 * Pas de @Transactional ici : la connexion PostgreSQL n'est pas gardée pendant l'appel réseau.
 */
@Service
public class RecipientService {

    private final LogisticsService logistics;
    private final OrderClient orders;

    public RecipientService(LogisticsService logistics, OrderClient orders) {
        this.logistics = logistics;
        this.orders = orders;
    }

    /** 503 si M3 ne répond pas : sans lui, cette réponse n'a aucun contenu utile. */
    public RecipientResponse findRecipient(Long parcelId) {
        return recipientOf(logistics.getParcel(parcelId).orderId());
    }

    /** Bordereau en texte. Repli : si M3 ne répond pas, il est imprimé quand même, sans l'adresse. */
    public String label(Long parcelId) {
        ShipmentResponse parcel = logistics.getParcel(parcelId);
        if (parcel.trackingNumber() == null) {
            throw new InvalidStateException("Parcel " + parcelId + " is not packed yet: no shipping label");
        }
        return """
                ===== DROPFLOW HUB - BORDEREAU D'EXPEDITION =====
                N° de suivi   : %s
                Transporteur  : %s
                Commande      : %d
                Destinataire  : %s
                Contenu       : %s
                Poids         : %d g
                A encaisser   : %s TND
                =================================================
                """.formatted(parcel.trackingNumber(), parcel.carrierName(), parcel.orderId(),
                recipientLine(parcel.orderId()),
                parcel.items().stream().map(RecipientService::describe).collect(Collectors.joining(", ")),
                parcel.packageWeightGrams(), parcel.codAmount());
    }

    private RecipientResponse recipientOf(Long orderId) {
        OrderView.Customer customer = orders.findOrder(orderId).customer();
        if (customer == null) {
            throw new ResourceNotFoundException("Customer of order", orderId);
        }
        return new RecipientResponse(orderId, customer.fullName(), customer.phone(), customer.address(), customer.city());
    }

    private String recipientLine(Long orderId) {
        try {
            RecipientResponse r = recipientOf(orderId);
            return Stream.of(r.fullName(), r.phone(), r.address(), r.city())
                    .filter(Objects::nonNull).filter(s -> !s.isBlank()).collect(Collectors.joining(", "));
        } catch (ServiceUnavailableException | ResourceNotFoundException e) {
            return "adresse indisponible, voir la commande " + orderId;
        }
    }

    /** "2 x TSHIRT-L" ; le SKU seul si la quantité est inconnue. */
    private static String describe(ItemResponse item) {
        String name = item.sku() != null ? item.sku() : item.productId();
        return item.quantity() != null ? item.quantity() + " x " + name : name;
    }
}
