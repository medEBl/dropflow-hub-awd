package tn.esprit.autoloc.transactionservice.service;

import org.springframework.stereotype.Service;
import tn.esprit.autoloc.transactionservice.dto.DeliverySettlementRequest;
import tn.esprit.autoloc.transactionservice.dto.SettlementRequestDTO;
import tn.esprit.autoloc.transactionservice.dto.SettlementResponse;
import tn.esprit.autoloc.transactionservice.dto.SettlementResponseDTO;
import tn.esprit.autoloc.transactionservice.exception.InvalidFinancialAmountException;

@Service
public class TransactionService {

    private final SettlementService settlementService;

    public TransactionService(SettlementService settlementService) {
        this.settlementService = settlementService;
    }

    public SettlementResponse processDeliveredOrder(DeliverySettlementRequest request) {
        if (request == null) {
            throw new InvalidFinancialAmountException("Settlement request is required");
        }
        SettlementRequestDTO settlementRequest = new SettlementRequestDTO();
        settlementRequest.setOrderId(request.getOrderId());
        settlementRequest.setSupplierId(request.getSupplierId());
        settlementRequest.setMerchantId(request.getMerchantId());
        settlementRequest.setSupplierPrice(request.getSupplierPrice());
        settlementRequest.setSellingPrice(request.getSellingPrice());
        settlementRequest.setOrderStatus("DELIVERED");

        SettlementResponseDTO processed = settlementService.processSettlement(settlementRequest);
        SettlementResponse response = new SettlementResponse();
        response.setOrderId(processed.getOrderId());
        response.setSellingPrice(processed.getSellingPrice());
        response.setSupplierPrice(processed.getSupplierPrice());
        response.setMargin(processed.getMargin());
        response.setCommissionRate(processed.getCommissionRate());
        response.setPlatformCommission(processed.getPlatformCommission());
        response.setSupplierEarning(processed.getSupplierEarning());
        response.setMerchantEarning(processed.getMerchantEarning());
        response.setStatus(processed.getStatus().name());
        return response;
    }
}
