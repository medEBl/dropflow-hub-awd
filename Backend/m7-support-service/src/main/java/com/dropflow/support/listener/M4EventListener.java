package com.dropflow.support.listener;

import com.dropflow.support.config.EventQueues;
import com.dropflow.support.event.EventLevel;
import com.dropflow.support.event.EventRecorder;
import com.dropflow.support.event.EventSource;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

/** M4 - Logistics: {@code shipment.delivered}, {@code shipment.failed} and {@code shipment.status.updated}. */
@Component
@RequiredArgsConstructor
public class M4EventListener {

    private final EventRecorder recorder;

    @RabbitListener(queues = EventQueues.SHIPMENTS)
    public void shipment(Message message) {
        boolean failed = "shipment.failed".equals(message.getMessageProperties().getReceivedRoutingKey());
        recorder.record(message, EventSource.M4, failed ? EventLevel.WARNING : EventLevel.INFO);
    }
}
