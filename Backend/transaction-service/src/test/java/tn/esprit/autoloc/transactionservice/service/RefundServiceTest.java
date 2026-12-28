package tn.esprit.autoloc.transactionservice.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tn.esprit.autoloc.transactionservice.dto.RefundRequestDTO;
import tn.esprit.autoloc.transactionservice.entity.MerchantWallet;
import tn.esprit.autoloc.transactionservice.entity.OrderSettlement;
import tn.esprit.autoloc.transactionservice.entity.TransactionHistory;
import tn.esprit.autoloc.transactionservice.enums.SettlementStatus;
import tn.esprit.autoloc.transactionservice.enums.TransactionType;
import tn.esprit.autoloc.transactionservice.exception.InsufficientBalanceException;
import tn.esprit.autoloc.transactionservice.exception.RefundAlreadyProcessedException;
import tn.esprit.autoloc.transactionservice.repository.MerchantWalletRepository;
import tn.esprit.autoloc.transactionservice.repository.OrderSettlementRepository;
import tn.esprit.autoloc.transactionservice.repository.TransactionHistoryRepository;

import java.math.BigDecimal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RefundServiceTest {

    @Mock private OrderSettlementRepository settlementRepository;
    @Mock private MerchantWalletRepository merchantWalletRepository;
    @Mock private TransactionHistoryRepository transactionHistoryRepository;
    private RefundService service;

    @BeforeEach
    void setUp() {
        service = new RefundService(settlementRepository, merchantWalletRepository, transactionHistoryRepository,
                mock(LedgerService.class));
    }

    @Test
    void refundCannotBeProcessedTwice() {
        OrderSettlement settlement = new OrderSettlement();
        settlement.setOrderId(99L);
        settlement.setStatus(SettlementStatus.REVERSED);
        when(settlementRepository.findLockedByOrderId(99L)).thenReturn(Optional.of(settlement));

        RefundRequestDTO request = new RefundRequestDTO();
        request.setOrderId(99L);
        assertThrows(RefundAlreadyProcessedException.class, () -> service.refundOrder(request));
        verifyNoInteractions(merchantWalletRepository);
        verify(transactionHistoryRepository, never()).save(any());
    }

    @Test
    void refundsCurrentNetEarningOnceWhenEnoughBalanceIsAvailable() {
        OrderSettlement settlement = processedSettlement();
        MerchantWallet wallet = wallet("13.50");
        when(settlementRepository.findLockedByOrderId(99L)).thenReturn(Optional.of(settlement));
        when(transactionHistoryRepository.existsByOrderIdAndTransactionType(99L, TransactionType.REFUND))
                .thenReturn(false);
        when(merchantWalletRepository.findByMerchantIdForUpdate("mrc_20")).thenReturn(Optional.of(wallet));
        when(transactionHistoryRepository.save(any(TransactionHistory.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        var response = service.refundOrder(request());

        assertEquals(new BigDecimal("0.00"), wallet.getAvailableBalance());
        assertEquals(SettlementStatus.REVERSED, settlement.getStatus());
        assertEquals(new BigDecimal("-13.50"), response.getAmount());
        verify(transactionHistoryRepository).save(argThat(history ->
                history.getTransactionType() == TransactionType.REFUND
                        && history.getAmount().compareTo(new BigDecimal("-13.50")) == 0));
    }

    @Test
    void refundAfterPayoutFailsWithoutChangingSettlementOrLedger() {
        OrderSettlement settlement = processedSettlement();
        MerchantWallet wallet = wallet("0.00");
        when(settlementRepository.findLockedByOrderId(99L)).thenReturn(Optional.of(settlement));
        when(transactionHistoryRepository.existsByOrderIdAndTransactionType(99L, TransactionType.REFUND))
                .thenReturn(false);
        when(merchantWalletRepository.findByMerchantIdForUpdate("mrc_20")).thenReturn(Optional.of(wallet));

        assertThrows(InsufficientBalanceException.class, () -> service.refundOrder(request()));

        assertEquals(SettlementStatus.PROCESSED, settlement.getStatus());
        assertEquals(new BigDecimal("0.00"), wallet.getAvailableBalance());
        verify(transactionHistoryRepository, never()).save(any());
    }

    @Test
    void insufficientAvailableBalanceDoesNotPartiallyRefund() {
        OrderSettlement settlement = processedSettlement();
        MerchantWallet wallet = wallet("5.00");
        when(settlementRepository.findLockedByOrderId(99L)).thenReturn(Optional.of(settlement));
        when(transactionHistoryRepository.existsByOrderIdAndTransactionType(99L, TransactionType.REFUND))
                .thenReturn(false);
        when(merchantWalletRepository.findByMerchantIdForUpdate("mrc_20")).thenReturn(Optional.of(wallet));

        assertThrows(InsufficientBalanceException.class, () -> service.refundOrder(request()));

        assertEquals(SettlementStatus.PROCESSED, settlement.getStatus());
        assertEquals(new BigDecimal("5.00"), wallet.getAvailableBalance());
        verify(transactionHistoryRepository, never()).save(any());
    }

    private OrderSettlement processedSettlement() {
        OrderSettlement settlement = new OrderSettlement();
        settlement.setOrderId(99L);
        settlement.setSupplierId("sup_10");
        settlement.setMerchantId("mrc_20");
        settlement.setMerchantEarning(new BigDecimal("13.50"));
        settlement.setStatus(SettlementStatus.PROCESSED);
        return settlement;
    }

    private MerchantWallet wallet(String balance) {
        MerchantWallet wallet = new MerchantWallet();
        wallet.setMerchantId("mrc_20");
        wallet.setAvailableBalance(new BigDecimal(balance));
        return wallet;
    }

    private RefundRequestDTO request() {
        RefundRequestDTO request = new RefundRequestDTO();
        request.setOrderId(99L);
        return request;
    }
}
