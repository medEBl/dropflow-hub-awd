package tn.esprit.autoloc.transactionservice.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import tn.esprit.autoloc.transactionservice.entity.LedgerEntry;

import java.util.List;

public interface LedgerEntryRepository extends JpaRepository<LedgerEntry, Long> {

    List<LedgerEntry> findByOrderIdOrderById(Long orderId);
}
