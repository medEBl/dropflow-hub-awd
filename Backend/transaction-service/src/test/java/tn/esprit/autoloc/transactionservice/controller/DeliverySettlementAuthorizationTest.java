package tn.esprit.autoloc.transactionservice.controller;

import org.junit.jupiter.api.Test;
import tn.esprit.autoloc.transactionservice.exception.UntrustedDeliverySourceException;
import tn.esprit.autoloc.transactionservice.service.PlatformCommissionService;
import tn.esprit.autoloc.transactionservice.service.PayoutService;
import tn.esprit.autoloc.transactionservice.service.RefundService;
import tn.esprit.autoloc.transactionservice.service.SettlementService;
import tn.esprit.autoloc.transactionservice.service.TransactionService;
import tn.esprit.autoloc.transactionservice.service.TrustedDeliverySource;
import tn.esprit.autoloc.transactionservice.service.WalletService;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;

class DeliverySettlementAuthorizationTest {

    @Test
    void allHttpSettlementRoutesRejectRequestsWithoutConfiguredTrustedToken() {
        TrustedDeliverySource trustedSource = new TrustedDeliverySource("");
        SettlementService settlementService = mock(SettlementService.class);

        assertThrows(UntrustedDeliverySourceException.class,
                () -> new FinancialTransactionController(
                        settlementService,
                        mock(WalletService.class),
                        mock(PayoutService.class),
                        mock(RefundService.class),
                        mock(PlatformCommissionService.class),
                        trustedSource
                ).settle(null, null));
        assertThrows(UntrustedDeliverySourceException.class,
                () -> new SettlementController(settlementService, trustedSource).processSettlement(null, null));
        assertThrows(UntrustedDeliverySourceException.class,
                () -> new TransactionController(mock(TransactionService.class), trustedSource)
                        .processDeliveredOrder(null, null));
    }
}
