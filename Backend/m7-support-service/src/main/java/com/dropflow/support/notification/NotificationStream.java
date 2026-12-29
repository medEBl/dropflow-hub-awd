package com.dropflow.support.notification;

import com.dropflow.support.notification.dto.NotificationResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * The browsers connected right now (Server-Sent Events). One thread does all the sending, so a slow browser never
 * delays the RabbitMQ listeners. The list is in memory: M7 runs as a single instance.
 */
@Slf4j
@Component
public class NotificationStream {

    /** Short enough that no proxy on the way closes a quiet connection. */
    private static final int HEARTBEAT_SECONDS = 20;

    private record Client(String username, Set<String> recipients, SseEmitter emitter) {
    }

    private final List<Client> clients = new CopyOnWriteArrayList<>();
    private final ScheduledExecutorService sender = Executors.newSingleThreadScheduledExecutor(task -> {
        Thread thread = new Thread(task, "notification-stream");
        thread.setDaemon(true);
        return thread;
    });

    public NotificationStream() {
        sender.scheduleWithFixedDelay(() -> clients.forEach(client -> push(client, SseEmitter.event().comment("alive"))),
                HEARTBEAT_SECONDS, HEARTBEAT_SECONDS, TimeUnit.SECONDS);
    }

    /** {@code maxDuration}: life left in the caller's token; after it the browser connects again with a new one. */
    public SseEmitter open(String username, Set<String> recipients, Duration maxDuration) {
        SseEmitter emitter = new SseEmitter(Math.max(1_000, maxDuration.toMillis()));
        Client client = new Client(username, recipients, emitter);
        emitter.onCompletion(() -> clients.remove(client));
        emitter.onError(error -> clients.remove(client));
        emitter.onTimeout(emitter::complete);
        clients.add(client);
        // Answers at once, so the browser knows it is connected; it retries 3 s after a cut
        sender.execute(() -> push(client, SseEmitter.event().name("ready").data("ok").reconnectTime(3_000)));
        return emitter;
    }

    void send(Notification notification) {
        sender.execute(() -> clients.stream()
                .filter(client -> client.recipients().contains(notification.getRecipient()))
                .forEach(client -> push(client, SseEmitter.event().name("notification")
                        .data(NotificationResponse.from(notification, client.username())))));
    }

    /** Open connections would otherwise hold the shutdown of M7 until its time limit. */
    @EventListener(ContextClosedEvent.class)
    void close() {
        sender.shutdownNow();
        clients.forEach(client -> client.emitter().complete());
        clients.clear();
    }

    private void push(Client client, SseEmitter.SseEventBuilder event) {
        try {
            client.emitter().send(event);
        } catch (IOException | IllegalStateException gone) {
            clients.remove(client);   // the page was closed
        } catch (RuntimeException e) {
            log.warn("Live notification not sent to {}", client.username(), e);
            clients.remove(client);
        }
    }
}
