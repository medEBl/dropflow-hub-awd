package com.dropflow.m2.service;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.dropflow.m2.domain.LogType;
import com.dropflow.m2.domain.Platform;
import com.dropflow.m2.domain.Shop;
import com.dropflow.m2.repository.ShopRepository;
import com.dropflow.m2.web.ApiExceptions;

@Service
public class ShopService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final ShopRepository shopRepository;
    private final IntegrationLogService logService;

    public ShopService(ShopRepository shopRepository, IntegrationLogService logService) {
        this.shopRepository = shopRepository;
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

    @Transactional(readOnly = true)
    public Shop get(UUID shopId) {
        return shopRepository.findById(shopId)
                .orElseThrow(() -> new ApiExceptions.NotFound("Boutique introuvable : " + shopId));
    }

    /** merchantId null = vue administrateur (toutes les boutiques). */
    @Transactional(readOnly = true)
    public List<Shop> list(String merchantId) {
        return merchantId == null ? shopRepository.findAll() : shopRepository.findByMerchantId(merchantId);
    }

    @Transactional
    public Shop setActive(UUID shopId, boolean active) {
        Shop shop = get(shopId);
        shop.setActive(active);
        return shop;
    }

    /** 32 octets aléatoires : le secret partagé que l'e-commerçant colle dans la configuration du webhook. */
    private static String newSecret() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return "whsec_" + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
