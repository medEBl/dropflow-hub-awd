package com.dropflow.support.listener;

import com.dropflow.support.config.EventQueues;
import com.dropflow.support.event.EventLevel;
import com.dropflow.support.event.EventRecorder;
import com.dropflow.support.event.EventSource;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

/** M1 - Product & Stock. {@code stock.low} (STOCK_LOW_ALERT) is a warning: a product is almost out of stock. */
@Component
@RequiredArgsConstructor
public class M1EventListener {

    private final EventRecorder recorder;

    @RabbitListener(queues = EventQueues.STOCK_LOW)
    public void stockLow(Message message) {
        recorder.record(message, EventSource.M1, EventLevel.WARNING);
    }
}
