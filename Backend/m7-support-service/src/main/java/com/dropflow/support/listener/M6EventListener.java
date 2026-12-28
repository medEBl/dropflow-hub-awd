package com.dropflow.support.listener;

import com.dropflow.support.config.EventQueues;
import com.dropflow.support.event.EventLevel;
import com.dropflow.support.event.EventRecorder;
import com.dropflow.support.event.EventSource;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

/** M6 - Exchanges. {@code exchange.logged} is sent at every status change, approval included. */
@Component
@RequiredArgsConstructor
public class M6EventListener {

    private final EventRecorder recorder;

    @RabbitListener(queues = EventQueues.EXCHANGE_LOGGED)
    public void exchangeLogged(Message message) {
        recorder.record(message, EventSource.M6, EventLevel.INFO);
    }
}
