package tn.esprit.autoloc.transactionservice.service;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import tn.esprit.autoloc.transactionservice.dto.CommissionRuleDTO;
import tn.esprit.autoloc.transactionservice.entity.CommissionRule;
import tn.esprit.autoloc.transactionservice.enums.CommissionRuleType;
import tn.esprit.autoloc.transactionservice.exception.CommissionRuleInForceException;
import tn.esprit.autoloc.transactionservice.exception.InvalidFinancialAmountException;
import tn.esprit.autoloc.transactionservice.exception.ResourceNotFoundException;
import tn.esprit.autoloc.transactionservice.repository.CommissionRuleRepository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** A rule that has started may explain past settlements: only a future one can change. */
class CommissionServiceTest {

    private final CommissionRuleRepository repository = mock(CommissionRuleRepository.class);
    private final CommissionService service = new CommissionService(repository, new BigDecimal("0.10"));

    private CommissionRule rule(LocalDate validFrom) {
        CommissionRule rule = new CommissionRule(CommissionRuleType.MARGIN, new BigDecimal("0.10"), validFrom);
        ReflectionTestUtils.setField(rule, "id", 1L);
        when(repository.findById(1L)).thenReturn(Optional.of(rule));
        when(repository.save(any())).thenAnswer(call -> call.getArgument(0));
        return rule;
    }

    private static CommissionRuleDTO change(LocalDate validFrom) {
        return new CommissionRuleDTO(null, CommissionRuleType.SALE, new BigDecimal("0.05"), validFrom);
    }

    @Test
    void aFutureRuleCanBeChangedAndDeleted() {
        CommissionRule rule = rule(LocalDate.now().plusDays(1));

        service.update(1L, change(LocalDate.now().plusDays(3)));
        assertEquals(CommissionRuleType.SALE, rule.getType());
        assertEquals(new BigDecimal("0.05"), rule.getRate());

        assertThrows(InvalidFinancialAmountException.class, () -> service.update(1L, change(LocalDate.now().minusDays(1))));

        service.delete(1L);
        verify(repository).delete(rule);
    }

    @Test
    void aRuleThatStartedIsLockedAndAnUnknownOneIsNotFound() {
        rule(LocalDate.now());

        assertThrows(CommissionRuleInForceException.class, () -> service.update(1L, change(LocalDate.now().plusDays(3))));
        assertThrows(CommissionRuleInForceException.class, () -> service.delete(1L));
        assertThrows(ResourceNotFoundException.class, () -> service.delete(2L));
        verify(repository, never()).delete(any());
    }
}
