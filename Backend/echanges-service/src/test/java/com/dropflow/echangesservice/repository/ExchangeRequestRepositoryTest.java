package com.dropflow.echangesservice.repository;

import com.dropflow.echangesservice.entity.ExchangeRequest;
import com.dropflow.echangesservice.entity.ReturnInspection;
import com.dropflow.echangesservice.entity.enums.ExchangeReason;
import com.dropflow.echangesservice.entity.enums.ExchangeStatus;
import com.dropflow.echangesservice.entity.enums.ItemCondition;
import com.dropflow.echangesservice.entity.enums.OrderVerification;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;

import static com.dropflow.echangesservice.repository.ExchangeRequestSpecifications.withFilters;
import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
class ExchangeRequestRepositoryTest {

    @Autowired
    private ExchangeRequestRepository exchangeRepository;

    @Autowired
    private ReturnInspectionRepository inspectionRepository;

    @Autowired
    private TestEntityManager em;

    private ExchangeRequest newRequest(String orderId, String merchantId, ExchangeStatus status) {
        ExchangeRequest r = new ExchangeRequest();
        r.setOrderId(orderId);
        r.setProductId("prd_1");
        r.setMerchantId(merchantId);
        r.setRequestedBy("agt_call_07");
        r.setReason(ExchangeReason.WRONG_SIZE);
        r.setQuantity(1);
        r.setReplacementProductId("prd_1");
        r.setStatus(status);
        r.setOrderVerification(OrderVerification.UNVERIFIED);
        return exchangeRepository.save(r);
    }

    /**
     * Enums must be plain VARCHAR columns, not native ENUM(...): with ddl-auto=update a new
     * enum constant would otherwise never reach the column and its inserts would fail.
     */
    @Test
    void enumColumnsAreVarchar() {
        @SuppressWarnings("unchecked")
        java.util.List<Object[]> rows = em.getEntityManager().createNativeQuery("""
                        SELECT LOWER(TABLE_NAME), LOWER(COLUMN_NAME), DATA_TYPE FROM INFORMATION_SCHEMA.COLUMNS
                        WHERE LOWER(TABLE_NAME) IN ('exchange_requests', 'return_inspections')
                          AND LOWER(COLUMN_NAME) IN ('status', 'reason', 'order_verification', 'item_condition')""")
                .getResultList();

        assertThat(rows).hasSize(4)
                .allSatisfy(row -> assertThat(row[2]).as("%s.%s", row[0], row[1]).isEqualTo("CHARACTER VARYING"));
    }

    @Test
    void savesRequestWithTimestampsAndVersion() {
        ExchangeRequest saved = newRequest("ord_1", "mrc_1", ExchangeStatus.PENDING_VERIFICATION);
        em.flush();

        assertThat(saved.getId()).isNotNull();
        assertThat(saved.getCreatedAt()).isNotNull();
        assertThat(saved.getUpdatedAt()).isNotNull();
        assertThat(saved.getVersion()).isZero();
    }

    @Test
    void cascadesInspectionThroughTheRequest() {
        ExchangeRequest request = newRequest("ord_2", "mrc_1", ExchangeStatus.PENDING_VERIFICATION);
        ReturnInspection inspection = new ReturnInspection();
        inspection.setInspectorAgentId("agt_log_03");
        inspection.setItemCondition(ItemCondition.INTACT_SEALED);
        inspection.setRestockEligible(true);
        request.attachInspection(inspection);
        request.setStatus(ExchangeStatus.INSPECTED);
        em.flush();
        em.clear();

        ExchangeRequest reloaded = exchangeRepository.findById(request.getId()).orElseThrow();
        assertThat(reloaded.getStatus()).isEqualTo(ExchangeStatus.INSPECTED);
        assertThat(reloaded.getInspection().getItemCondition()).isEqualTo(ItemCondition.INTACT_SEALED);
        assertThat(reloaded.getInspection().getInspectedAt()).isNotNull();
        assertThat(inspectionRepository.existsByExchangeRequestId(request.getId())).isTrue();
    }

    @Test
    void filtersByStatusOrderAndMerchant() {
        newRequest("ord_10", "mrc_A", ExchangeStatus.PENDING_VERIFICATION);
        newRequest("ord_11", "mrc_A", ExchangeStatus.INSPECTED);
        newRequest("ord_12", "mrc_B", ExchangeStatus.PENDING_VERIFICATION);

        assertThat(exchangeRepository.findAll(withFilters(null, null, null))).hasSize(3);
        assertThat(exchangeRepository.findAll(withFilters(ExchangeStatus.PENDING_VERIFICATION, null, null))).hasSize(2);
        assertThat(exchangeRepository.findAll(withFilters(null, null, "mrc_A"))).hasSize(2);
        assertThat(exchangeRepository.findAll(withFilters(ExchangeStatus.PENDING_VERIFICATION, null, "mrc_A")))
                .extracting(ExchangeRequest::getOrderId).containsExactly("ord_10");
        assertThat(exchangeRepository.findAll(withFilters(null, "ord_12", " "))).hasSize(1);
    }

    @Test
    void detectsOpenDuplicateOnlyForOpenStatuses() {
        newRequest("ord_20", "mrc_A", ExchangeStatus.REJECTED);
        assertThat(exchangeRepository.existsByOrderIdAndProductIdAndStatusIn(
                "ord_20", "prd_1", ExchangeStatus.openStatuses())).isFalse();

        newRequest("ord_20", "mrc_A", ExchangeStatus.INSPECTED);
        assertThat(exchangeRepository.existsByOrderIdAndProductIdAndStatusIn(
                "ord_20", "prd_1", ExchangeStatus.openStatuses())).isTrue();
    }
}
