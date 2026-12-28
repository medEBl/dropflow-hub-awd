package com.dropflow.echangesservice.dto;

import com.dropflow.echangesservice.entity.enums.ItemCondition;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class InspectionRequestValidationTest {

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    @Test
    void intactAndRestockEligibleIsValid() {
        var dto = new InspectionRequest("agt_log_03", ItemCondition.INTACT_SEALED, true, null);
        assertThat(validator.validate(dto)).isEmpty();
    }

    @Test
    void damagedButRestockEligibleIsRejected() {
        var dto = new InspectionRequest("agt_log_03", ItemCondition.DAMAGED_BY_CUSTOMER, true, null);
        assertThat(validator.validate(dto))
                .extracting(v -> v.getPropertyPath().toString())
                .containsExactly("restockConsistent");
    }

    @Test
    void damagedAndNotRestockEligibleIsValid() {
        var dto = new InspectionRequest("agt_log_03", ItemCondition.DAMAGED_BY_CUSTOMER, false, null);
        assertThat(validator.validate(dto)).isEmpty();
    }

    @Test
    void missingFieldsAreReported() {
        var dto = new InspectionRequest(" ", null, null, null);
        assertThat(validator.validate(dto))
                .extracting(v -> v.getPropertyPath().toString())
                // inspectorAgentId is no longer checked here: it comes from the token (S8), see CurrentUser
                .containsExactlyInAnyOrder("itemCondition", "restockEligible");
    }
}
