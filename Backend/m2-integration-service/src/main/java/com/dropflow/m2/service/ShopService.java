package com.dropflow.m2.service;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.dropflow.m2.domain.LogType;
import com.dropflow.m2.domain.Platform;
import com.dropflow.m2.domain.Shop;
import com.dropflow.m2.repository.RawOrderRepository;
import com.dropflow.m2.repository.ShopRepository;
import com.dropflow.m2.web.ApiExceptions;

@Service
public class ShopService {

    private static final Logger log = LoggerFactory.getLogger(ShopService.class);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final ShopRepository shopRepository;
    private final RawOrderRepository rawOrderRepository;
    private final IntegrationLogService logService;

    public ShopService(ShopRepository shopRepository, RawOrderRepository rawOrderRepository, IntegrationLogService logService) {
        this.shopRepository = shopRepository;
        this.rawOrderRepository = rawOrderRepository;
        this.logService = logService;
    }

    @Transactional
    public Shop connect(String name, Platform platform, String domain, String merchantId) {
        String normalizedDomain = domain.trim().toLowerCase();
        if (shopRepository.existsByDomainIgnoreCase(normalizedDomain)) {
            throw new ApiExceptions.Conflict("Une boutique est déjà connectée pour le domaine " + normalizedDomain);
        }
        Shop shop = shopRepository.save(new Shop(name.trim(), platform, normalizedDomain, newSecret(), merchantId));
        logService.log(shop.getId(), null, LogType.SHOP_CONNECTED, platform + " " + normalizedDomain);
        return shop;
    }

    /** La boutique d'un autre e-commerçant répond 404, comme si elle n'existait pas. merchantId null = personnel. */
    @Transactional(readOnly = true)
    public Shop get(UUID shopId, String merchantId) {
        return shopRepository.findById(shopId)
                .filter(shop -> merchantId == null || merchantId.equals(shop.getMerchantId()))
                .orElseThrow(() -> new ApiExceptions.NotFound("Boutique introuvable : " + shopId));
    }

    /** merchantId null = vue administrateur (toutes les boutiques). */
    @Transactional(readOnly = true)
    public List<Shop> list(String merchantId) {
        return merchantId == null ? shopRepository.findAll() : shopRepository.findByMerchantId(merchantId);
    }

    @Transactional
    public Shop setActive(UUID shopId, boolean active, String merchantId) {
        Shop shop = get(shopId, merchantId);
        shop.setActive(active);
        return shop;
    }

    @Transactional
    public Shop update(UUID shopId, String name, String domain, String merchantId) {
        Shop shop = get(shopId, merchantId);
        String normalizedDomain = domain.trim().toLowerCase();
        if (shopRepository.existsByDomainIgnoreCaseAndIdNot(normalizedDomain, shopId)) {
            throw new ApiExceptions.Conflict("Une boutique est déjà connectée pour le domaine " + normalizedDomain);
        }
        shop.rename(name.trim(), normalizedDomain);
        return shop;
    }

    /** Une boutique qui a reçu des commandes garde son historique : on la désactive au lieu de la supprimer. */
    @Transactional
    public void delete(UUID shopId, String merchantId) {
        Shop shop = get(shopId, merchantId);
        if (rawOrderRepository.existsByShopId(shopId)) {
            throw new ApiExceptions.Conflict("Cette boutique a déjà reçu des commandes : désactivez-la au lieu de la supprimer");
        }
        shopRepository.delete(shop);
        log.info("event=shop_deleted shopId={} domain={}", shopId, shop.getDomain());
    }

    /** 32 octets aléatoires : le secret partagé que l'e-commerçant colle dans la configuration du webhook. */
    private static String newSecret() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return "whsec_" + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
