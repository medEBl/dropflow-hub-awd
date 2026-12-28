package tn.esprit.autoloc.transactionservice.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tn.esprit.autoloc.transactionservice.entity.LedgerEntry;
import tn.esprit.autoloc.transactionservice.repository.LedgerEntryRepository;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/** Writes balanced ledger lines, always inside the transaction that changes the wallets. */
@Service
public class LedgerService {

    /** Cash collected from the final customers. */
    public static final String COD = "COD";
    public static final String BANK = "BANK";
    public static final String PLATFORM = "PLATFORM";

    private final LedgerEntryRepository repository;

    public LedgerService(LedgerEntryRepository repository) {
        this.repository = repository;
    }

    public static String merchant(String id) {
        return "MERCHANT:" + id;
    }

    public static String supplier(String id) {
        return "SUPPLIER:" + id;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void post(Long orderId, Long payoutId, List<LedgerEntry> lines) {
        BigDecimal balance = lines.stream().map(line -> line.getDebit().subtract(line.getCredit()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (balance.signum() != 0) {
            throw new IllegalStateException("Unbalanced ledger entry: " + balance);
        }
        LocalDateTime now = LocalDateTime.now();
        repository.saveAll(lines.stream()
                .filter(line -> line.getDebit().signum() != 0 || line.getCredit().signum() != 0)
                .map(line -> line.attachTo(orderId, payoutId, now)).toList());
    }
}
