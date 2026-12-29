package com.dropflow.m2.service;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.dropflow.m2.domain.ImportedOrder;
import com.dropflow.m2.domain.IntegrationLog;
import com.dropflow.m2.domain.RawOrder;
import com.dropflow.m2.domain.RawOrderStatus;
import com.dropflow.m2.domain.Shop;
import com.dropflow.m2.repository.ImportedOrderRepository;
import com.dropflow.m2.repository.IntegrationLogRepository;
import com.dropflow.m2.repository.RawOrderRepository;
import com.dropflow.m2.repository.ShopRepository;
import com.dropflow.m2.web.ApiExceptions;

/** Lectures pour les écrans de suivi : commandes reçues par boutique, détail, journal. */
@Service
@Transactional(readOnly = true)
public class OrderQueryService {

    public record OrderView(RawOrder raw, Optional<ImportedOrder> imported) {
    }

    private final RawOrderRepository rawOrderRepository;
    private final ImportedOrderRepository importedOrderRepository;
    private final IntegrationLogRepository logRepository;
    private final ShopRepository shopRepository;

    public OrderQueryService(RawOrderRepository rawOrderRepository, ImportedOrderRepository importedOrderRepository,
                             IntegrationLogRepository logRepository, ShopRepository shopRepository) {
        this.rawOrderRepository = rawOrderRepository;
        this.importedOrderRepository = importedOrderRepository;
        this.logRepository = logRepository;
        this.shopRepository = shopRepository;
    }

    public List<OrderView> ordersOfShop(UUID shopId, RawOrderStatus status) {
        List<RawOrder> raws = status == null
                ? rawOrderRepository.findByShopIdOrderByReceivedAtDesc(shopId)
                : rawOrderRepository.findByShopIdAndStatusOrderByReceivedAtDesc(shopId, status);
        return raws.stream().map(raw -> new OrderView(raw, importedOrderRepository.findById(raw.getId()))).toList();
    }

    /** La commande d'un autre e-commerçant répond 404, comme si elle n'existait pas. merchantId null = personnel. */
    public OrderView order(UUID rawOrderId, String merchantId) {
        RawOrder raw = rawOrderRepository.findById(rawOrderId)
                .filter(found -> merchantId == null || merchantId.equals(found.getShop().getMerchantId()))
                .orElseThrow(() -> new ApiExceptions.NotFound("Commande reçue introuvable : " + rawOrderId));
        return new OrderView(raw, importedOrderRepository.findById(rawOrderId));
    }

    public List<IntegrationLog> logs(UUID shopId) {
        return logRepository.findTop100ByShopIdOrderByCreatedAtDesc(shopId);
    }

    /** Journal de toutes les boutiques d'un e-commerçant ; merchantId null = personnel, toutes les boutiques. */
    public List<IntegrationLog> logsOfMerchant(String merchantId) {
        if (merchantId == null) {
            return logRepository.findTop100ByOrderByCreatedAtDesc();
        }
        List<UUID> shopIds = shopRepository.findByMerchantId(merchantId).stream().map(Shop::getId).toList();
        return logRepository.findTop100ByShopIdInOrderByCreatedAtDesc(shopIds);
    }
}
