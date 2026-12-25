package tn.esprit.autoloc.transactionservice.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class OrderDeliveredEvent {

    private Long orderId;
    private Long supplierId;
    private Long merchantId;
    private BigDecimal supplierPrice;
    private BigDecimal sellingPrice;
    private String orderStatus;
}
