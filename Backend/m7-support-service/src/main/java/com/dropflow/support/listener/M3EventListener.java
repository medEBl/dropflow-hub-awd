package com.dropflow.support.listener;

import com.dropflow.support.config.EventQueues;
import com.dropflow.support.event.EventLevel;
import com.dropflow.support.event.EventRecorder;
import com.dropflow.support.event.EventSource;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

/** M3 - Orders & call center. A cancelled order is a warning. */
@Component
@RequiredArgsConstructor
public class M3EventListener {

    private final EventRecorder recorder;

    @RabbitListener(queues = EventQueues.ORDERS_CONFIRMED)
    public void orderConfirmed(Message message) {
        recorder.record(message, EventSource.M3, EventLevel.INFO);
    }

    @RabbitListener(queues = EventQueues.ORDERS_CANCELLED)
    public void orderCancelled(Message message) {
        recorder.record(message, EventSource.M3, EventLevel.WARNING);
    }
}
