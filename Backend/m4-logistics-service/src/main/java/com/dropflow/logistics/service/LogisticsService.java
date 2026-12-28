package com.dropflow.logistics.service;

import com.dropflow.logistics.config.RabbitMQConfig;
import com.dropflow.logistics.dto.*;
import com.dropflow.logistics.entity.*;
import com.dropflow.logistics.entity.Package; // explicite : évite le conflit avec java.lang.Package
import com.dropflow.logistics.enums.*;
import com.dropflow.logistics.event.ExchangeApprovedEvent;
import com.dropflow.logistics.event.OrderConfirmedEvent;
import com.dropflow.logistics.event.ParcelDeliveredEvent;
import com.dropflow.logistics.event.ShipmentStatusUpdatedEvent;
import com.dropflow.logistics.exception.InvalidStateException;
import com.dropflow.logistics.exception.ResourceNotFoundException;
import com.dropflow.logistics.producer.LogisticsEventProducer;
import com.dropflow.logistics.repository.CarrierRepository;
import com.dropflow.logistics.repository.PickupRequestRepository;
import com.dropflow.logistics.repository.ShipmentRepository;
import com.dropflow.logistics.security.CurrentUser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Logique métier de M4. Chaque méthode publique = une transaction PostgreSQL.
 * Les événements sont publiés après le commit (voir LogisticsEventProducer).
 */
@Service
@Transactional
public class LogisticsService {

    private static final Logger log = LoggerFactory.getLogger(LogisticsService.class);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final ShipmentRepository shipmentRepository;
    private final PickupRequestRepository pickupRepository;
    private final CarrierRepository carrierRepository;
    private final LogisticsEventProducer publisher;
    private final CurrentUser currentUser;

    public LogisticsService(ShipmentRepository shipmentRepository, PickupRequestRepository pickupRepository,
                            CarrierRepository carrierRepository, LogisticsEventProducer publisher,
                            CurrentUser currentUser) {
        this.shipmentRepository = shipmentRepository;
        this.pickupRepository = pickupRepository;
        this.carrierRepository = carrierRepository;
        this.publisher = publisher;
        this.currentUser = currentUser;
    }

    // ================================================================ événements entrants (asynchrone)

    /** ORDER_CONFIRMED (M3) -> colis + mission de collecte TO_COLLECT. Renvoie false si déjà traité. */
    public boolean createShipmentForOrder(OrderConfirmedEvent event) {
        if (event == null || event.orderId() == null) {
            throw new IllegalArgumentException("ORDER_CONFIRMED without orderId");
        }
        if (shipmentRepository.existsBySourceEventKey(Shipment.orderEventKey(event.orderId()))) {
            log.info("ORDER_CONFIRMED already processed for order {}", event.orderId());
            return false;
        }
        Shipment shipment = Shipment.forOrder(event.orderId(), event.merchantId(), itemsOf(event), event.codAmount());
        shipment.schedulePickup(event.supplierId(), Instant.now());
        shipmentRepository.save(shipment);
        publishStatus(shipment, RabbitMQConfig.RK_SHIPMENT_STATUS_UPDATED, null);
        return true;
    }

    /** Tous les articles du message ; sans "items", seulement le premier (productId / variantSku), quantité inconnue. */
    private static List<ShipmentItem> itemsOf(OrderConfirmedEvent event) {
        if (event.items() == null || event.items().isEmpty()) {
            return List.of(new ShipmentItem(event.productId(), event.variantSku(), null));
        }
        return event.items().stream().map(item -> {
            if (item.variantSku() == null || item.variantSku().isBlank() || item.quantity() == null || item.quantity() < 1) {
                throw new IllegalArgumentException("ORDER_CONFIRMED item without variantSku or quantity >= 1: " + item);
            }
            return new ShipmentItem(item.productId(), item.variantSku(), item.quantity());
        }).toList();
    }

    /** EXCHANGE_APPROVED (M6) -> colis de remplacement. Renvoie false si déjà traité. */
    public boolean createShipmentForExchange(ExchangeApprovedEvent event) {
        if (event == null || event.exchangeId() == null || event.orderId() == null
                || event.replacementSku() == null || event.replacementSku().isBlank()) {
            throw new IllegalArgumentException("EXCHANGE_APPROVED without exchangeId / orderId / replacementSku");
        }
        if (event.quantity() != null && event.quantity() < 1) {
            throw new IllegalArgumentException("EXCHANGE_APPROVED with quantity < 1: " + event.quantity());
        }
        Long orderId = parseOrderId(event.orderId());
        if (shipmentRepository.existsBySourceEventKey(Shipment.exchangeEventKey(event.exchangeId()))) {
            log.info("EXCHANGE_APPROVED already processed for exchange {}", event.exchangeId());
            return false;
        }
        Shipment shipment = Shipment.forExchange(event.exchangeId(), orderId, event.merchantId(),
                event.replacementProductId(), event.replacementSku(),
                event.quantity() != null ? event.quantity() : 1);
        shipment.schedulePickup(null, Instant.now());
        shipmentRepository.save(shipment);
        publishStatus(shipment, RabbitMQConfig.RK_SHIPMENT_STATUS_UPDATED, null);
        return true;
    }

    /** M6 envoie l'id de commande M3 en texte ("12") ; les ids M3 sont des nombres. */
    private static Long parseOrderId(String orderId) {
        try {
            return Long.valueOf(orderId.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("EXCHANGE_APPROVED orderId is not an M3 order id: " + orderId);
        }
    }

    // ================================================================ collectes fournisseur

    @Transactional(readOnly = true)
    public List<PickupResponse> listPickups(PickupStatus status) {
        return pickupRepository.search(status).stream().map(LogisticsMapper::toResponse).toList();
    }

    /** L'agent confirme l'enlèvement chez le fournisseur, ou signale le produit indisponible. */
    public PickupResponse collect(Long pickupId, CollectRequest request) {
        PickupRequest pickup = pickupRepository.findById(pickupId)
                .orElseThrow(() -> new ResourceNotFoundException("Pickup", pickupId));
        Shipment shipment = pickup.getShipment();
        String agentId = currentUser.actor(request != null ? request.logisticsAgentId() : null);
        String notes = request != null ? request.notes() : null;

        if (request == null || request.isProductAvailable()) {
            shipment.markCollected(agentId, notes);
            publishStatus(shipment, RabbitMQConfig.RK_SHIPMENT_STATUS_UPDATED, null);
        } else {
            String reason = notes != null ? notes : "Product unavailable at supplier";
            shipment.markAnomaly(agentId, reason);
            publishStatus(shipment, RabbitMQConfig.RK_SHIPMENT_STATUS_UPDATED, reason);
        }
        return LogisticsMapper.toResponse(pickup);
    }

    // ================================================================ colis

    /** Un marchand ne voit que ses colis (merchant_id du token) ; le personnel les voit tous. */
    @Transactional(readOnly = true)
    public List<ShipmentResponse> listParcels(ShipmentStatus status) {
        return shipmentRepository.search(status, currentUser.merchantScope()).stream().map(LogisticsMapper::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public ShipmentResponse getParcel(Long id) {
        Shipment shipment = getShipment(id);
        String merchantId = currentUser.merchantScope();
        if (merchantId != null && !merchantId.equals(shipment.getMerchantId())) {
            throw new ResourceNotFoundException("Parcel", id); // 404 : ne pas révéler le colis d'un autre marchand
        }
        return LogisticsMapper.toResponse(shipment);
    }

    /** Contrôle qualité + emballage + bordereau (trackingNumber unique). */
    public PackResponse pack(Long id, PackRequest request) {
        Shipment shipment = getShipment(id);
        Carrier carrier = carrierRepository.findByNameIgnoreCase(request.carrierName().trim())
                .orElseGet(() -> carrierRepository.save(new Carrier(request.carrierName().trim(), CarrierType.MANUAL)));
        Package details = new Package(request.packageWeightGrams(), request.dimensions(),
                "/api/logistics/parcels/" + id + "/label");
        QualityCheck check = new QualityCheck(CheckResult.PASSED, request.qualityNotes(),
                currentUser.actor(request.logisticsAgentId()), Instant.now());

        shipment.pack(carrier, details, check, newTrackingNumber());
        shipmentRepository.flush(); // la contrainte UNIQUE sur trackingNumber est vérifiée ici
        publishStatus(shipment, RabbitMQConfig.RK_SHIPMENT_STATUS_UPDATED, null);
        return LogisticsMapper.toPackResponse(shipment);
    }

    /** Remise au transporteur : PACKED -> IN_TRANSIT (409 sinon). */
    public ShipmentResponse ship(Long id) {
        Shipment shipment = getShipment(id);
        shipment.dispatch();
        publishStatus(shipment, RabbitMQConfig.RK_SHIPMENT_STATUS_UPDATED, null);
        return LogisticsMapper.toResponse(shipment);
    }

    /** Livraison + encaissement COD : publie PARCEL_DELIVERED pour M5. */
    public ShipmentResponse deliver(Long id, DeliverRequest request) {
        Shipment shipment = getShipment(id);
        shipment.markDelivered(request != null ? request.codCollected() : null);
        publishStatus(shipment, RabbitMQConfig.RK_SHIPMENT_STATUS_UPDATED, null);
        if (shipment.getType() == ShipmentType.ORDER) {
            // Un colis de remplacement (échange) n'a rien encaissé : pas de répartition financière à faire.
            publisher.publish(RabbitMQConfig.RK_SHIPMENT_DELIVERED, new ParcelDeliveredEvent(
                    shipment.getOrderId(), shipment.getTrackingNumber(), shipment.getCodCollected(),
                    shipment.getDeliveredAt()));
        }
        return LogisticsMapper.toResponse(shipment);
    }

    /** Livraison échouée : IN_TRANSIT -> FAILED, publié sur shipment.failed (M5 trace les frais, M3/M7 suivent). */
    public ShipmentResponse fail(Long id, FailRequest request) {
        Shipment shipment = getShipment(id);
        shipment.markFailed(request.reason());
        publishStatus(shipment, RabbitMQConfig.RK_SHIPMENT_FAILED, request.reason());
        return LogisticsMapper.toResponse(shipment);
    }

    /** Bordereau d'expédition en texte (la génération PDF est prévue dans une itération suivante). */
    @Transactional(readOnly = true)
    public String label(Long id) {
        Shipment s = getShipment(id);
        if (s.getTrackingNumber() == null) {
            throw new InvalidStateException("Parcel " + id + " is not packed yet: no shipping label");
        }
        return """
                ===== DROPFLOW HUB - BORDEREAU D'EXPEDITION =====
                N° de suivi   : %s
                Transporteur  : %s
                Commande      : %d
                Contenu       : %s
                Poids         : %d g
                A encaisser   : %s TND
                =================================================
                """.formatted(s.getTrackingNumber(), s.getCarrier().getName(), s.getOrderId(),
                contentOf(s), s.getPackage().getWeightGrams(), s.getCodAmount());
    }

    // ================================================================ utilitaires

    /** "2 x TSHIRT-L, 1 x MUG" ; le SKU seul si la quantité est inconnue. */
    private static String contentOf(Shipment s) {
        return s.getItems().stream().map(i -> {
            String name = i.getSku() != null ? i.getSku() : i.getProductId();
            return i.getQuantity() != null ? i.getQuantity() + " x " + name : name;
        }).collect(Collectors.joining(", "));
    }

    private Shipment getShipment(Long id) {
        return shipmentRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Parcel", id));
    }

    /** "TN-" + 6 chiffres, comme dans le contrat (TN-994812). On re-tire en cas de collision. */
    private String newTrackingNumber() {
        for (int attempt = 0; attempt < 20; attempt++) {
            String candidate = "TN-%06d".formatted(RANDOM.nextInt(1_000_000));
            if (!shipmentRepository.existsByTrackingNumber(candidate)) {
                return candidate;
            }
        }
        throw new IllegalStateException("Unable to generate a unique tracking number");
    }

    private void publishStatus(Shipment s, String routingKey, String reason) {
        publisher.publish(routingKey, new ShipmentStatusUpdatedEvent(s.getId(), s.getOrderId(),
                s.getTrackingNumber(), s.getStatus().name(), reason));
    }
}
