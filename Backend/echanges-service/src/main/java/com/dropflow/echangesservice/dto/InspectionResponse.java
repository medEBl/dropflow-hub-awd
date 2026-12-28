package com.dropflow.echangesservice.dto;

import com.dropflow.echangesservice.entity.enums.ItemCondition;

import java.time.Instant;

public record InspectionResponse(
        Long id,
        String inspectorAgentId,
        ItemCondition itemCondition,
        boolean restockEligible,
        String notes,
        Instant inspectedAt
) {
}
