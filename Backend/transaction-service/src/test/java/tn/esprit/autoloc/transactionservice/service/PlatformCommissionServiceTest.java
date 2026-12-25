package tn.esprit.autoloc.transactionservice.service;

import org.junit.jupiter.api.Test;
import tn.esprit.autoloc.transactionservice.enums.TransactionHistoryStatus;
import tn.esprit.autoloc.transactionservice.enums.TransactionType;
import tn.esprit.autoloc.transactionservice.repository.TransactionHistoryRepository;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PlatformCommissionServiceTest {

    @Test
    void commissionApiReadsCompletedCommissionEntriesFromOperationalLedger() {
        TransactionHistoryRepository repository = mock(TransactionHistoryRepository.class);
        when(repository.sumByTransactionTypeAndStatus(
                TransactionType.PLATFORM_COMMISSION,
                TransactionHistoryStatus.COMPLETED
        )).thenReturn(new BigDecimal("24.00"));

        var response = new PlatformCommissionService(repository).getTotalCommissions();

        assertEquals(new BigDecimal("24.00"), response.getTotalCommissions());
        verify(repository).sumByTransactionTypeAndStatus(
                TransactionType.PLATFORM_COMMISSION,
                TransactionHistoryStatus.COMPLETED
        );
    }
}
