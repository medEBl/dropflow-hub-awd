package tn.esprit.autoloc.transactionservice.repository;

import tn.esprit.autoloc.transactionservice.entity.Transaction;
import tn.esprit.autoloc.transactionservice.enums.WalletType;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface TransactionRepository extends JpaRepository<Transaction, Long> {

    List<Transaction> findByOrderId(Long orderId);

    List<Transaction> findByOwnerIdAndWalletType(String ownerId, WalletType walletType);

    boolean existsByOrderId(Long orderId);
}
