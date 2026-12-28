package tn.esprit.autoloc.transactionservice.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import tn.esprit.autoloc.transactionservice.entity.CommissionRule;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface CommissionRuleRepository extends JpaRepository<CommissionRule, Long> {

    Optional<CommissionRule> findFirstByValidFromLessThanEqualOrderByValidFromDescIdDesc(LocalDate date);

    List<CommissionRule> findAllByOrderByValidFromDescIdDesc();
}
