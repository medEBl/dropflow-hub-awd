package tn.esprit.autoloc.transactionservice.controller;

import tn.esprit.autoloc.transactionservice.security.WalletAccess;
import tn.esprit.autoloc.transactionservice.service.CommissionService;
import tn.esprit.autoloc.transactionservice.service.DeliveredOrderService;
import org.junit.jupiter.api.Test;
import tn.esprit.autoloc.transactionservice.exception.UntrustedDeliverySourceException;
import tn.esprit.autoloc.transactionservice.dto.SettlementRequestDTO;
import tn.esprit.autoloc.transactionservice.service.PlatformCommissionService;
import tn.esprit.autoloc.transactionservice.service.PayoutService;
import tn.esprit.autoloc.transactionservice.service.RefundService;
import tn.esprit.autoloc.transactionservice.service.SettlementService;
import tn.esprit.autoloc.transactionservice.service.TransactionService;
import tn.esprit.autoloc.transactionservice.service.TrustedDeliverySource;
import tn.esprit.autoloc.transactionservice.service.WalletService;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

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
                        trustedSource,
                        new WalletAccess(),
                        mock(CommissionService.class)
                ).settle(null, null));
        assertThrows(UntrustedDeliverySourceException.class,
                () -> new SettlementController(
                        settlementService, trustedSource, mock(DeliveredOrderService.class), new WalletAccess()).processSettlement(null, null));
        assertThrows(UntrustedDeliverySourceException.class,
                () -> new TransactionController(mock(TransactionService.class), trustedSource)
                        .processDeliveredOrder(null, null));
    }

    @Test
    void settlementWithConfiguredTrustedTokenContinuesToSettlementService() {
        SettlementService settlementService = mock(SettlementService.class);
        SettlementController controller = new SettlementController(
                settlementService, new TrustedDeliverySource("trusted-delivery-token"),
                mock(DeliveredOrderService.class), new WalletAccess());

        controller.processSettlement("trusted-delivery-token", new SettlementRequestDTO());

        verify(settlementService).processSettlement(org.mockito.ArgumentMatchers.any());
    }
}
