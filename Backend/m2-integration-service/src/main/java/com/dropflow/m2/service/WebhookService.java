package com.dropflow.m2.service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;
import java.util.function.UnaryOperator;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import com.dropflow.m2.adapter.PlatformAdapter;
import com.dropflow.m2.adapter.PlatformAdapters;
import com.dropflow.m2.adapter.WebhookSignature;
import com.dropflow.m2.domain.LogType;
import com.dropflow.m2.domain.RawOrder;
import com.dropflow.m2.domain.Shop;
import com.dropflow.m2.messaging.event.M2Events;
import com.dropflow.m2.messaging.EventPublisher;
import com.dropflow.m2.repository.RawOrderRepository;
import com.dropflow.m2.repository.ShopRepository;
import com.dropflow.m2.web.ApiExceptions;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Réception d'un webhook : vérifier la signature, stocker le brut, répondre vite (202).
 * Le traitement (normalisation, appel à M1) se fait ensuite, de façon asynchrone via RabbitMQ :
 * une plateforme comme Shopify abandonne un webhook qui ne répond pas en quelques secondes.
 *
 * Volontairement sans @Transactional : chaque save est validé avant la publication de WEBHOOK_RECEIVED,
 * sinon le listener pourrait lire la ligne avant qu'elle soit visible.
 */
@Service
public class WebhookService {

    public record Result(RawOrder rawOrder, boolean duplicate) {
    }

    private final ShopRepository shopRepository;
    private final RawOrderRepository rawOrderRepository;
    private final PlatformAdapters adapters;
    private final EventPublisher publisher;
    private final IntegrationLogService logService;
    private final ObjectMapper objectMapper;

    public WebhookService(ShopRepository shopRepository, RawOrderRepository rawOrderRepository, PlatformAdapters adapters,
                          EventPublisher publisher, IntegrationLogService logService, ObjectMapper objectMapper) {
        this.shopRepository = shopRepository;
        this.rawOrderRepository = rawOrderRepository;
        this.adapters = adapters;
        this.publisher = publisher;
        this.logService = logService;
        this.objectMapper = objectMapper;
    }

    /** @param headers lecture d'un en-tête HTTP par son nom (l'en-tête de signature dépend de la plateforme) */
    public Result receive(UUID shopId, byte[] body, UnaryOperator<String> headers) {
        Shop shop = shopRepository.findById(shopId)
                .orElseThrow(() -> new ApiExceptions.NotFound("Boutique introuvable : " + shopId));
        if (!shop.isActive()) {
            throw new ApiExceptions.Conflict("La boutique " + shop.getDomain() + " est désactivée");
        }

        PlatformAdapter adapter = adapters.forPlatform(shop.getPlatform());
        if (!WebhookSignature.isValid(body, shop.getWebhookSecret(), headers.apply(adapter.signatureHeader()))) {
            logService.log(shopId, null, LogType.SIGNATURE_REJECTED, "En-tête " + adapter.signatureHeader() + " absent ou invalide");
            throw new ApiExceptions.InvalidSignature("Signature " + adapter.signatureHeader() + " absente ou invalide");
        }

        JsonNode payload = parse(body);
        String externalOrderId = adapter.externalOrderId(payload);
        if (externalOrderId == null) {
            throw new ApiExceptions.BadPayload("Le payload ne contient pas d'identifiant de commande (champ « id »)");
        }

        Optional<RawOrder> existing = rawOrderRepository.findByShopIdAndExternalOrderId(shopId, externalOrderId);
        if (existing.isPresent()) {
            return duplicate(existing.get());
        }

        RawOrder rawOrder;
        try {
            rawOrder = rawOrderRepository.save(new RawOrder(shop, externalOrderId, new String(body, StandardCharsets.UTF_8)));
        } catch (DataIntegrityViolationException raceWithSameWebhook) {
            return duplicate(rawOrderRepository.findByShopIdAndExternalOrderId(shopId, externalOrderId).orElseThrow());
        }

        logService.log(shopId, rawOrder.getId(), LogType.WEBHOOK_RECEIVED,
                shop.getPlatform() + " commande " + externalOrderId);
        publisher.webhookReceived(M2Events.WebhookReceived.of(rawOrder.getId(), shopId, shop.getPlatform().name(), externalOrderId));
        return new Result(rawOrder, false);
    }

    private Result duplicate(RawOrder rawOrder) {
        logService.log(rawOrder.getShop().getId(), rawOrder.getId(), LogType.WEBHOOK_DUPLICATE,
                "Commande " + rawOrder.getExternalOrderId() + " déjà reçue (" + rawOrder.getStatus() + ")");
        return new Result(rawOrder, true);
    }

    private JsonNode parse(byte[] body) {
        try {
            JsonNode node = objectMapper.readTree(body);
            if (node == null || !node.isObject()) {
                throw new ApiExceptions.BadPayload("Le corps doit être un objet JSON");
            }
            return node;
        } catch (JsonProcessingException e) {
            throw new ApiExceptions.BadPayload("JSON invalide : " + e.getOriginalMessage());
        } catch (IOException e) {
            throw new ApiExceptions.BadPayload("Corps illisible : " + e.getMessage());
        }
    }
}
