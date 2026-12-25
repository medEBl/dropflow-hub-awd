package com.dropflow.support.listener;

import com.dropflow.support.config.EventQueues;
import com.dropflow.support.event.EventLevel;
import com.dropflow.support.event.EventRecorder;
import com.dropflow.support.event.EventSource;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

/**
 * M5 - Transactions. M5 does not send any event yet: every message it publishes on {@code dropflow.events.topic}
 * with a key starting with {@code transactions.} will be logged here without any change in M7.
 */
@Component
@RequiredArgsConstructor
public class M5EventListener {

    private final EventRecorder recorder;

    @RabbitListener(queues = EventQueues.TRANSACTIONS)
    public void transaction(Message message) {
        recorder.record(message, EventSource.M5, EventLevel.INFO);
    }
}
