package com.dropflow.echangesservice.mapper;

import com.dropflow.echangesservice.dto.CreateExchangeRequest;
import com.dropflow.echangesservice.dto.ExchangeResponse;
import com.dropflow.echangesservice.dto.ExchangeStatusResponse;
import com.dropflow.echangesservice.dto.InspectionRequest;
import com.dropflow.echangesservice.dto.InspectionResponse;
import com.dropflow.echangesservice.dto.UpdateExchangeRequest;
import com.dropflow.echangesservice.entity.ExchangeRequest;
import com.dropflow.echangesservice.entity.ReturnInspection;
import com.dropflow.echangesservice.integration.Skus;
import org.springframework.stereotype.Component;

/**
 * Plain DTO <-> entity mapping. Business fields (status, orderVerification, decision)
 * are set by the service layer, never here.
 */
@Component
public class ExchangeMapper {

    public ExchangeRequest toEntity(CreateExchangeRequest dto) {
        ExchangeRequest entity = new ExchangeRequest();
        entity.setOrderId(dto.orderId().trim());
        entity.setProductId(dto.productId().trim());
        entity.setReturnedSku(Skus.normalize(dto.returnedSku()));
        entity.setMerchantId(dto.merchantId().trim());
        entity.setRequestedBy(dto.requestedBy().trim());
        entity.setReason(dto.reason());
        entity.setDescription(dto.description());
        entity.setQuantity(dto.quantity());
        entity.setReplacementProductId(replacement(dto.replacementProductId(), entity));
        return entity;
    }

    public void apply(UpdateExchangeRequest dto, ExchangeRequest entity) {
        entity.setReason(dto.reason());
        entity.setDescription(dto.description());
        entity.setQuantity(dto.quantity());
        entity.setReplacementProductId(replacement(dto.replacementProductId(), entity));
    }

    /** Nothing chosen = the same product again. */
    private static String replacement(String wanted, ExchangeRequest entity) {
        return wanted == null || wanted.isBlank() ? entity.getProductId() : wanted.trim();
    }

    public ReturnInspection toEntity(InspectionRequest dto) {
        ReturnInspection entity = new ReturnInspection();
        entity.setInspectorAgentId(dto.inspectorAgentId().trim());
        entity.setItemCondition(dto.itemCondition());
        entity.setRestockEligible(dto.restockEligible());
        entity.setNotes(dto.notes());
        return entity;
    }

    public ExchangeResponse toResponse(ExchangeRequest entity) {
        return new ExchangeResponse(
                entity.getId(),
                entity.getOrderId(),
                entity.getProductId(),
                entity.getReturnedSku(),
                entity.getMerchantId(),
                entity.getRequestedBy(),
                entity.getReason(),
                entity.getDescription(),
                entity.getQuantity(),
                entity.getReplacementProductId(),
                entity.getReplacementSku(),
                entity.getStatus(),
                entity.getOrderVerification(),
                entity.getDecidedBy(),
                entity.getDecisionReason(),
                entity.getDecidedAt(),
                entity.getCreatedAt(),
                entity.getUpdatedAt(),
                entity.getInspection() == null ? null : toResponse(entity.getInspection()));
    }

    public InspectionResponse toResponse(ReturnInspection entity) {
        return new InspectionResponse(
                entity.getId(),
                entity.getInspectorAgentId(),
                entity.getItemCondition(),
                entity.isRestockEligible(),
                entity.getNotes(),
                entity.getInspectedAt());
    }

    public ExchangeStatusResponse toStatusResponse(ExchangeRequest entity) {
        return new ExchangeStatusResponse(entity.getId(), entity.getStatus());
    }
}
