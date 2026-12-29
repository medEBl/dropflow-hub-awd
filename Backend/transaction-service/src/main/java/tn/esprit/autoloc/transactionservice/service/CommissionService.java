package tn.esprit.autoloc.transactionservice.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.esprit.autoloc.transactionservice.dto.CommissionRuleDTO;
import tn.esprit.autoloc.transactionservice.entity.CommissionRule;
import tn.esprit.autoloc.transactionservice.enums.CommissionRuleType;
import tn.esprit.autoloc.transactionservice.exception.CommissionRuleInForceException;
import tn.esprit.autoloc.transactionservice.exception.InvalidFinancialAmountException;
import tn.esprit.autoloc.transactionservice.exception.ResourceNotFoundException;
import tn.esprit.autoloc.transactionservice.repository.CommissionRuleRepository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;

/** Finds the commission rule in force. Without any rule in the database, the configured rate applies to the margin. */
@Service
public class CommissionService {

    private final CommissionRuleRepository repository;
    private final BigDecimal defaultRate;

    public CommissionService(CommissionRuleRepository repository,
                             @Value("${dropflow.finance.commission-rate:0.10}") BigDecimal defaultRate) {
        if (defaultRate.signum() < 0 || defaultRate.compareTo(BigDecimal.ONE) > 0) {
            throw new IllegalArgumentException("Commission rate must be between 0 and 1");
        }
        this.repository = repository;
        this.defaultRate = defaultRate;
    }

    public CommissionRule ruleFor(LocalDate date) {
        return repository.findFirstByValidFromLessThanEqualOrderByValidFromDescIdDesc(date)
                .orElseGet(() -> new CommissionRule(CommissionRuleType.MARGIN, defaultRate, date));
    }

    /** Never more than the margin: the platform cannot make a merchant lose money on an order. */
    public static BigDecimal commission(CommissionRule rule, BigDecimal margin, BigDecimal codCollected) {
        BigDecimal base = rule.getType() == CommissionRuleType.SALE ? codCollected : margin;
        return base.multiply(rule.getRate()).setScale(2, RoundingMode.HALF_UP).min(margin);
    }

    @Transactional(readOnly = true)
    public List<CommissionRuleDTO> list() {
        return repository.findAllByOrderByValidFromDescIdDesc().stream().map(CommissionService::toDto).toList();
    }

    @Transactional
    public CommissionRuleDTO create(CommissionRuleDTO request) {
        return toDto(repository.save(new CommissionRule(request.type(), request.rate(), startDate(request))));
    }

    @Transactional
    public CommissionRuleDTO update(Long id, CommissionRuleDTO request) {
        CommissionRule rule = notStarted(id);
        rule.change(request.type(), request.rate(), startDate(request));
        return toDto(repository.save(rule));
    }

    @Transactional
    public void delete(Long id) {
        repository.delete(notStarted(id));
    }

    /** A rule in force may already explain a settlement: only a future rule can be changed or removed. */
    private CommissionRule notStarted(Long id) {
        CommissionRule rule = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Commission rule not found"));
        if (!rule.getValidFrom().isAfter(LocalDate.now())) {
            throw new CommissionRuleInForceException(id);
        }
        return rule;
    }

    private static LocalDate startDate(CommissionRuleDTO request) {
        LocalDate validFrom = request.validFrom() == null ? LocalDate.now() : request.validFrom();
        if (validFrom.isBefore(LocalDate.now())) {
            throw new InvalidFinancialAmountException("A commission rule cannot start in the past");
        }
        return validFrom;
    }

    private static CommissionRuleDTO toDto(CommissionRule rule) {
        return new CommissionRuleDTO(rule.getId(), rule.getType(), rule.getRate(), rule.getValidFrom());
    }
}
