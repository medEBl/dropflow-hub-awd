package com.dropflow.support.listener;

import com.dropflow.support.config.EventQueues;
import com.dropflow.support.event.EventLevel;
import com.dropflow.support.event.EventRecorder;
import com.dropflow.support.event.EventSource;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

/** M2 - Shop integration. A webhook that could not be imported is a warning. */
@Component
@RequiredArgsConstructor
public class M2EventListener {

    private final EventRecorder recorder;

    @RabbitListener(queues = EventQueues.WEBHOOKS_RECEIVED)
    public void webhookReceived(Message message) {
        recorder.record(message, EventSource.M2, EventLevel.INFO);
    }

    @RabbitListener(queues = EventQueues.ORDERS_IMPORTED)
    public void orderImported(Message message) {
        recorder.record(message, EventSource.M2, EventLevel.INFO);
    }

    @RabbitListener(queues = EventQueues.WEBHOOKS_SYNC_FAILED)
    public void syncFailed(Message message) {
        recorder.record(message, EventSource.M2, EventLevel.WARNING);
    }
}
