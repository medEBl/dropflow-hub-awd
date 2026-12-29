package tn.esprit.autoloc.transactionservice.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tn.esprit.autoloc.transactionservice.dto.PayoutRequestDTO;
import tn.esprit.autoloc.transactionservice.dto.PayoutStatusUpdateDTO;
import tn.esprit.autoloc.transactionservice.dto.PayoutUpdateDTO;
import tn.esprit.autoloc.transactionservice.entity.MerchantWallet;
import tn.esprit.autoloc.transactionservice.entity.Payout;
import tn.esprit.autoloc.transactionservice.entity.PayoutMovement;
import tn.esprit.autoloc.transactionservice.enums.PayoutStatus;
import tn.esprit.autoloc.transactionservice.enums.PayoutMovementType;
import tn.esprit.autoloc.transactionservice.exception.InsufficientBalanceException;
import tn.esprit.autoloc.transactionservice.exception.InvalidFinancialAmountException;
import tn.esprit.autoloc.transactionservice.exception.InvalidPayoutStatusTransitionException;
import tn.esprit.autoloc.transactionservice.exception.ResourceNotFoundException;
import tn.esprit.autoloc.transactionservice.repository.MerchantWalletRepository;
import tn.esprit.autoloc.transactionservice.repository.PayoutRepository;
import tn.esprit.autoloc.transactionservice.repository.PayoutMovementRepository;

import java.math.BigDecimal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PayoutServiceTest {

    @Mock private MerchantWalletRepository merchantWalletRepository;
    @Mock private PayoutRepository payoutRepository;
    @Mock private PayoutMovementRepository payoutMovementRepository;
    @Mock private LedgerService ledgerService;
    private PayoutService service;

    @BeforeEach
    void setUp() {
        service = new PayoutService(merchantWalletRepository, payoutRepository, payoutMovementRepository, ledgerService);
    }

    @Test
    void payoutDeductsAvailableBalance() {
        MerchantWallet wallet = wallet("500.00");
        when(payoutRepository.findByIdempotencyKey("request-1")).thenReturn(Optional.empty());
        when(merchantWalletRepository.findByMerchantIdForUpdate("mrc_20")).thenReturn(Optional.of(wallet));
        when(payoutRepository.saveAndFlush(any())).thenAnswer(invocation -> invocation.getArgument(0));

        service.requestPayout("mrc_20", payout("200.00", "request-1"));

        assertEquals(new BigDecimal("300.00"), wallet.getAvailableBalance());
        verify(payoutRepository).saveAndFlush(any());
        org.mockito.ArgumentCaptor<PayoutMovement> movement =
                org.mockito.ArgumentCaptor.forClass(PayoutMovement.class);
        verify(payoutMovementRepository).save(movement.capture());
        assertEquals(PayoutMovementType.RESERVATION, movement.getValue().getMovementType());
        assertEquals(new BigDecimal("-200.00"), movement.getValue().getBalanceChange());
    }

    @Test
    void payoutAboveBalanceIsRejected() {
        when(payoutRepository.findByIdempotencyKey("request-1")).thenReturn(Optional.empty());
        when(merchantWalletRepository.findByMerchantIdForUpdate("mrc_20")).thenReturn(Optional.of(wallet("100.00")));

        assertThrows(InsufficientBalanceException.class,
                () -> service.requestPayout("mrc_20", payout("200.00", "request-1")));
        verify(payoutRepository, never()).saveAndFlush(any());
    }

    @Test
    void negativePayoutAmountIsRejected() {
        assertThrows(InvalidFinancialAmountException.class,
                () -> service.requestPayout("mrc_20", payout("-1.00", "request-1")));
        verifyNoInteractions(merchantWalletRepository, payoutRepository);
    }

    @Test
    void sameIdempotencyKeyDoesNotDeductTwice() {
        var existing = new tn.esprit.autoloc.transactionservice.entity.Payout();
        existing.setOwnerId("mrc_20");
        existing.setAmount(new BigDecimal("200.00"));
        existing.setIdempotencyKey("request-1");
        when(payoutRepository.findByIdempotencyKey("request-1")).thenReturn(Optional.of(existing));

        service.requestPayout("mrc_20", payout("200.00", "request-1"));

        verifyNoInteractions(merchantWalletRepository);
        verify(payoutRepository, never()).saveAndFlush(any());
        verifyNoInteractions(payoutMovementRepository);
    }

    @Test
    void rejectingRequestedPayoutRestoresReservedFundsOnce() {
        Payout payout = new Payout();
        payout.setOwnerId("mrc_20");
        payout.setWalletType(tn.esprit.autoloc.transactionservice.enums.WalletType.MERCHANT);
        payout.setAmount(new BigDecimal("200.00"));
        payout.setStatus(PayoutStatus.REQUESTED);
        MerchantWallet wallet = wallet("300.00");
        when(payoutRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(payout));
        when(merchantWalletRepository.findByMerchantIdForUpdate("mrc_20")).thenReturn(Optional.of(wallet));
        when(payoutRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(merchantWalletRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        PayoutStatusUpdateDTO update = new PayoutStatusUpdateDTO();
        update.setStatus(PayoutStatus.REJECTED);
        service.updatePayoutStatus(1L, update);
        assertThrows(InvalidPayoutStatusTransitionException.class,
                () -> service.updatePayoutStatus(1L, update));

        assertEquals(new BigDecimal("500.00"), wallet.getAvailableBalance());
        assertEquals(PayoutStatus.REJECTED, payout.getStatus());
        verify(merchantWalletRepository, times(1)).save(wallet);
        org.mockito.ArgumentCaptor<PayoutMovement> movement =
                org.mockito.ArgumentCaptor.forClass(PayoutMovement.class);
        verify(payoutMovementRepository).save(movement.capture());
        assertEquals(PayoutMovementType.REJECTED, movement.getValue().getMovementType());
        assertEquals(new BigDecimal("200.00"), movement.getValue().getBalanceChange());
    }

    @Test
    void approvingTwiceIsRefusedAndPostsTheLedgerOnce() {
        Payout payout = new Payout();
        payout.setOwnerId("mrc_20");
        payout.setAmount(new BigDecimal("200.00"));
        payout.setStatus(PayoutStatus.REQUESTED);
        when(payoutRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(payout));
        when(payoutRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        service.decide(1L, PayoutStatus.APPROVED, "ok");
        assertThrows(InvalidPayoutStatusTransitionException.class,
                () -> service.decide(1L, PayoutStatus.APPROVED, "again"));

        assertEquals(PayoutStatus.APPROVED, payout.getStatus());
        assertEquals("ok", payout.getAdminNote());
        verify(ledgerService, times(1)).post(any(), any(), any());
        verify(payoutRepository, times(1)).save(payout);
    }

    @Test
    void paidPayoutCannotBeProcessedAgainWithAnotherStatus() {
        Payout payout = new Payout();
        payout.setStatus(PayoutStatus.PAID);
        when(payoutRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(payout));
        PayoutStatusUpdateDTO update = new PayoutStatusUpdateDTO();
        update.setStatus(PayoutStatus.REJECTED);

        assertThrows(InvalidPayoutStatusTransitionException.class,
                () -> service.updatePayoutStatus(1L, update));
        verifyNoInteractions(merchantWalletRepository);
    }

    @Test
    void genericStatusUpdateCannotConfirmUnverifiedExternalPayment() {
        Payout payout = new Payout();
        payout.setStatus(PayoutStatus.APPROVED);
        when(payoutRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(payout));
        PayoutStatusUpdateDTO update = new PayoutStatusUpdateDTO();
        update.setStatus(PayoutStatus.PAID);

        assertThrows(InvalidPayoutStatusTransitionException.class,
                () -> service.updatePayoutStatus(1L, update));

        assertEquals(PayoutStatus.APPROVED, payout.getStatus());
        verifyNoInteractions(merchantWalletRepository, payoutMovementRepository);
        verify(payoutRepository, never()).save(any());
    }

    @Test
    void cancellingRequestedPayoutRestoresReservationAndRecordsOneMovement() {
        Payout payout = new Payout();
        payout.setOwnerId("mrc_20");
        payout.setWalletType(tn.esprit.autoloc.transactionservice.enums.WalletType.MERCHANT);
        payout.setAmount(new BigDecimal("200.00"));
        payout.setStatus(PayoutStatus.REQUESTED);
        MerchantWallet wallet = wallet("300.00");
        when(payoutRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(payout));
        when(merchantWalletRepository.findByMerchantIdForUpdate("mrc_20")).thenReturn(Optional.of(wallet));
        when(payoutRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(merchantWalletRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        PayoutStatusUpdateDTO update = new PayoutStatusUpdateDTO();
        update.setStatus(PayoutStatus.CANCELLED);

        service.updatePayoutStatus(1L, update);
        assertThrows(InvalidPayoutStatusTransitionException.class,
                () -> service.updatePayoutStatus(1L, update));

        assertEquals(new BigDecimal("500.00"), wallet.getAvailableBalance());
        org.mockito.ArgumentCaptor<PayoutMovement> movement =
                org.mockito.ArgumentCaptor.forClass(PayoutMovement.class);
        verify(payoutMovementRepository).save(movement.capture());
        assertEquals(PayoutMovementType.CANCELLED, movement.getValue().getMovementType());
        assertEquals(new BigDecimal("200.00"), movement.getValue().getBalanceChange());
    }

    @Test
    void theOwnerCorrectsTheAccountThenCancelsAndGetsTheMoneyBack() {
        Payout payout = requested();
        MerchantWallet wallet = wallet("300.00");
        when(payoutRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(payout));
        when(merchantWalletRepository.findByMerchantIdForUpdate("mrc_20")).thenReturn(Optional.of(wallet));
        when(payoutRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        service.updateAccount(1L, "mrc_20", new PayoutUpdateDTO("BANK_TRANSFER", " RIB 2 "));
        assertEquals("RIB 2", payout.getPaymentDetails());

        service.cancel(1L, "mrc_20");
        assertEquals(PayoutStatus.CANCELLED, payout.getStatus());
        assertEquals(new BigDecimal("500.00"), wallet.getAvailableBalance());
        verify(payoutRepository, never()).delete(any());

        assertThrows(InvalidPayoutStatusTransitionException.class, () -> service.cancel(1L, "mrc_20"));
        assertEquals(new BigDecimal("500.00"), wallet.getAvailableBalance());
    }

    @Test
    void anotherMerchantsPayoutDoesNotExistAndADecidedOneIsLocked() {
        Payout payout = requested();
        when(payoutRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(payout));
        PayoutUpdateDTO account = new PayoutUpdateDTO("BANK_TRANSFER", "RIB 2");

        assertThrows(ResourceNotFoundException.class, () -> service.updateAccount(1L, "mrc_21", account));
        assertThrows(ResourceNotFoundException.class, () -> service.cancel(1L, "mrc_21"));

        payout.setStatus(PayoutStatus.APPROVED);
        assertThrows(InvalidPayoutStatusTransitionException.class, () -> service.updateAccount(1L, "mrc_20", account));
        assertThrows(InvalidPayoutStatusTransitionException.class, () -> service.cancel(1L, "mrc_20"));
        verifyNoInteractions(merchantWalletRepository, payoutMovementRepository);
    }

    private static Payout requested() {
        Payout payout = new Payout();
        payout.setOwnerId("mrc_20");
        payout.setWalletType(tn.esprit.autoloc.transactionservice.enums.WalletType.MERCHANT);
        payout.setAmount(new BigDecimal("200.00"));
        payout.setStatus(PayoutStatus.REQUESTED);
        return payout;
    }

    private MerchantWallet wallet(String balance) {
        MerchantWallet wallet = new MerchantWallet();
        wallet.setMerchantId("mrc_20");
        wallet.setAvailableBalance(new BigDecimal(balance));
        return wallet;
    }

    private PayoutRequestDTO payout(String amount, String key) {
        PayoutRequestDTO request = new PayoutRequestDTO();
        request.setAmount(new BigDecimal(amount));
        request.setIdempotencyKey(key);
        return request;
    }
}
