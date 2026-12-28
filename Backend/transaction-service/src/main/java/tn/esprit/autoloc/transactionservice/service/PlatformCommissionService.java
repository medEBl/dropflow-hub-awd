package tn.esprit.autoloc.transactionservice.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.esprit.autoloc.transactionservice.dto.PlatformCommissionResponseDTO;
import tn.esprit.autoloc.transactionservice.enums.TransactionHistoryStatus;
import tn.esprit.autoloc.transactionservice.enums.TransactionType;
import tn.esprit.autoloc.transactionservice.repository.TransactionHistoryRepository;

import java.math.BigDecimal;

@Service
public class PlatformCommissionService {

    private final TransactionHistoryRepository transactionHistoryRepository;

    public PlatformCommissionService(TransactionHistoryRepository transactionHistoryRepository) {
        this.transactionHistoryRepository = transactionHistoryRepository;
    }

    @Transactional(readOnly = true)
    public PlatformCommissionResponseDTO getTotalCommissions() {
        BigDecimal total = transactionHistoryRepository.sumByTransactionTypeAndStatus(
                TransactionType.PLATFORM_COMMISSION, TransactionHistoryStatus.COMPLETED);
        return new PlatformCommissionResponseDTO(total);
    }
}
