package tn.esprit.autoloc.transactionservice.listener;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import tn.esprit.autoloc.transactionservice.config.RabbitMQConfig;
import tn.esprit.autoloc.transactionservice.dto.OrderDeliveredEvent;
import tn.esprit.autoloc.transactionservice.dto.SettlementRequestDTO;
import tn.esprit.autoloc.transactionservice.exception.OrderAlreadySettledException;
import tn.esprit.autoloc.transactionservice.service.SettlementService;

@Component
public class OrderDeliveredListener {

    private static final Logger logger = LoggerFactory.getLogger(OrderDeliveredListener.class);

    private final SettlementService settlementService;

    public OrderDeliveredListener(SettlementService settlementService) {
        this.settlementService = settlementService;
    }

    @RabbitListener(
            queues = RabbitMQConfig.ORDER_QUEUE,
            containerFactory = "rabbitListenerContainerFactory"
    )
    public void handleOrderDelivered(OrderDeliveredEvent event) {
        if (event == null) {
            throw new IllegalArgumentException("Order-delivered event must not be null");
        }
        if (event.getOrderStatus() == null || !"DELIVERED".equalsIgnoreCase(event.getOrderStatus().trim())) {
            throw new IllegalArgumentException("Order status must be DELIVERED");
        }

        logger.info("======================================");
        logger.info("RABBITMQ - ORDER DELIVERED EVENT");
        logger.info("Order ID: {}", event.getOrderId());
        logger.info("Supplier ID: {}", event.getSupplierId());
        logger.info("Merchant ID: {}", event.getMerchantId());
        logger.info("Supplier Price: {}", event.getSupplierPrice());
        logger.info("Selling Price: {}", event.getSellingPrice());
        logger.info("Order Status: {}", event.getOrderStatus());
        logger.info("======================================");

        SettlementRequestDTO request = new SettlementRequestDTO();
        request.setOrderId(event.getOrderId());
        request.setSupplierId(event.getSupplierId());
        request.setMerchantId(event.getMerchantId());
        request.setSupplierPrice(event.getSupplierPrice());
        request.setSellingPrice(event.getSellingPrice());
        request.setOrderStatus(event.getOrderStatus());

        try {
            settlementService.processSettlement(request);
        } catch (OrderAlreadySettledException duplicate) {
            logger.info("Ignoring duplicate delivered-order event for orderId={}", event.getOrderId());
        }
    }
}
