package tn.esprit.autoloc.transactionservice.service;

import org.junit.jupiter.api.Test;
import tn.esprit.autoloc.transactionservice.entity.TransactionHistory;
import tn.esprit.autoloc.transactionservice.entity.PayoutMovement;
import tn.esprit.autoloc.transactionservice.enums.TransactionHistoryStatus;
import tn.esprit.autoloc.transactionservice.enums.PayoutMovementType;
import tn.esprit.autoloc.transactionservice.enums.TransactionType;
import tn.esprit.autoloc.transactionservice.repository.MerchantWalletRepository;
import tn.esprit.autoloc.transactionservice.repository.PayoutMovementRepository;
import tn.esprit.autoloc.transactionservice.repository.SupplierWalletRepository;
import tn.esprit.autoloc.transactionservice.repository.TransactionHistoryRepository;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class WalletServiceTest {

    @Test
    void supplierHistoryReadsPositiveSupplierEarningsFromOperationalLedger() {
        TransactionHistory supplierEarning = new TransactionHistory(
                1001L,
                "sup_10",
                "mrc_25",
                TransactionType.SUPPLIER_EARNING,
                new BigDecimal("20.00"),
                "Supplier collected payment directly on delivery",
                TransactionHistoryStatus.COMPLETED
        );
        TransactionHistory merchantEarning = new TransactionHistory(
                1001L,
                "sup_10",
                "mrc_25",
                TransactionType.MERCHANT_EARNING,
                new BigDecimal("13.50"),
                "Merchant earning after platform commission",
                TransactionHistoryStatus.COMPLETED
        );
        TransactionHistoryRepository historyRepository = mock(TransactionHistoryRepository.class);
        when(historyRepository.findBySupplierIdOrderByCreatedAtDesc("sup_10"))
                .thenReturn(List.of(supplierEarning, merchantEarning));
        WalletService service = new WalletService(
                mock(SupplierWalletRepository.class),
                mock(MerchantWalletRepository.class),
                historyRepository,
                mock(PayoutMovementRepository.class)
        );

        var history = service.getSupplierHistory("sup_10");

        assertEquals(1, history.size());
        assertEquals(1001L, history.get(0).getOrderId());
        assertEquals(TransactionType.SUPPLIER_EARNING, history.get(0).getTransactionType());
        assertEquals(new BigDecimal("20.00"), history.get(0).getAmount());
    }

    @Test
    void merchantHistoryUsesImmutablePersistedPayoutMovements() {
        TransactionHistoryRepository historyRepository = mock(TransactionHistoryRepository.class);
        when(historyRepository.findByMerchantIdOrderByCreatedAtDesc("mrc_25")).thenReturn(List.of());
        PayoutMovement reservation = movement(
                40L, PayoutMovementType.RESERVATION, new BigDecimal("-100.00"), LocalDateTime.now().minusMinutes(1));
        PayoutMovement release = movement(
                40L, PayoutMovementType.REJECTED, new BigDecimal("100.00"), LocalDateTime.now());
        PayoutMovementRepository movementRepository = mock(PayoutMovementRepository.class);
        when(movementRepository.findByMerchantIdOrderByCreatedAtDesc("mrc_25"))
                .thenReturn(List.of(release, reservation));
        WalletService service = new WalletService(
                mock(SupplierWalletRepository.class),
                mock(MerchantWalletRepository.class),
                historyRepository,
                movementRepository
        );

        var history = service.getMerchantHistory("mrc_25");

        assertEquals(2, history.size());
        assertEquals("REJECTED", history.get(0).getStatus());
        assertEquals(new BigDecimal("100.00"), history.get(0).getAmount());
        assertEquals("RESERVATION", history.get(1).getStatus());
        assertEquals(new BigDecimal("-100.00"), history.get(1).getAmount());
        assertEquals(40L, history.get(0).getPayoutId());
    }

    private PayoutMovement movement(
            Long payoutId,
            PayoutMovementType type,
            BigDecimal balanceChange,
            LocalDateTime createdAt) {
        PayoutMovement movement = mock(PayoutMovement.class);
        when(movement.getPayoutId()).thenReturn(payoutId);
        when(movement.getMerchantId()).thenReturn("mrc_25");
        when(movement.getMovementType()).thenReturn(type);
        when(movement.getPayoutAmount()).thenReturn(new BigDecimal("100.00"));
        when(movement.getBalanceChange()).thenReturn(balanceChange);
        when(movement.getCreatedAt()).thenReturn(createdAt);
        return movement;
    }
}
