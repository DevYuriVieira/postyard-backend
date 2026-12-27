package com.postyard.dispatch.infrastructure.web;

import com.postyard.dispatch.application.port.out.RealtimeStreamPort;
import com.postyard.dispatch.domain.model.RealtimeEvent;
import com.postyard.dispatch.infrastructure.config.DispatchProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;

@Component
public class SseEmitterHub implements RealtimeStreamPort {

    private static final Logger log = LoggerFactory.getLogger(SseEmitterHub.class);

    private final Set<SseEmitter> emitters = new CopyOnWriteArraySet<>();
    private final long timeoutMs;
    private final int maxSubscribers;

    public SseEmitterHub(DispatchProperties properties) {
        this.timeoutMs = properties.sseTimeoutMs();
        this.maxSubscribers = Math.max(1, properties.maxSseSubscribers());
    }

    public SseEmitter subscribe() {
        if (emitters.size() >= maxSubscribers) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Maximum SSE subscriber limit reached");
        }
        SseEmitter emitter = new SseEmitter(timeoutMs);
        emitters.add(emitter);
        emitter.onCompletion(() -> emitters.remove(emitter));
        emitter.onTimeout(() -> evict(emitter));
        emitter.onError(ex -> emitters.remove(emitter));

        sendSafely(emitter, "CONNECTED", Map.of("timestamp", Instant.now().toString()));
        return emitter;
    }

    @Override
    public void broadcast(RealtimeEvent event) {
        for (SseEmitter emitter : emitters) {
            sendSafely(emitter, event.eventType(), event);
        }
    }

    @Scheduled(fixedDelay = 15000)
    public void sendKeepAlive() {
        if (emitters.isEmpty()) {
            return;
        }
        Map<String, String> payload = Map.of("timestamp", Instant.now().toString());
        for (SseEmitter emitter : emitters) {
            sendSafely(emitter, "HEARTBEAT", payload);
        }
    }

    public int activeSubscribers() {
        return emitters.size();
    }

    private void sendSafely(SseEmitter emitter, String eventName, Object data) {
        // Synchronize per emitter because Spring MVC SseEmitter.send() is not thread-safe across broadcast and keepalive.
        synchronized (emitter) {
            try {
                emitter.send(SseEmitter.event().name(eventName).data(data, MediaType.APPLICATION_JSON));
            } catch (Exception ex) {
                log.debug("Evicting disconnected SSE subscriber: {}", ex.getMessage());
                evict(emitter);
            }
        }
    }

    private void evict(SseEmitter emitter) {
        emitters.remove(emitter);
        try {
            emitter.complete();
        } catch (Exception ignored) {
        }
    }
}
