package com.postyard.dispatch.infrastructure.web;

import com.postyard.dispatch.application.port.out.RealtimeStreamPort;
import com.postyard.dispatch.domain.model.RealtimeEvent;
import com.postyard.dispatch.infrastructure.config.DispatchProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;

@Component
public class SseEmitterHub implements RealtimeStreamPort {

    private static final Logger log = LoggerFactory.getLogger(SseEmitterHub.class);

    private final Set<SseEmitter> emitters = new CopyOnWriteArraySet<>();
    private final long timeoutMs;

    public SseEmitterHub(DispatchProperties properties) {
        this.timeoutMs = properties.sseTimeoutMs();
    }

    public SseEmitter subscribe() {
        SseEmitter emitter = new SseEmitter(timeoutMs);
        emitters.add(emitter);
        emitter.onCompletion(() -> emitters.remove(emitter));
        emitter.onTimeout(() -> {
            emitters.remove(emitter);
            emitter.complete();
        });
        emitter.onError(ex -> emitters.remove(emitter));

        try {
            emitter.send(SseEmitter.event()
                    .name("CONNECTED")
                    .data(Map.of("timestamp", Instant.now().toString()), MediaType.APPLICATION_JSON));
        } catch (IOException ex) {
            emitters.remove(emitter);
            emitter.completeWithError(ex);
        }
        return emitter;
    }

    @Override
    public void broadcast(RealtimeEvent event) {
        for (SseEmitter emitter : emitters) {
            try {
                emitter.send(SseEmitter.event()
                        .name(event.eventType())
                        .data(event, MediaType.APPLICATION_JSON));
            } catch (Exception ex) {
                emitters.remove(emitter);
                log.debug("Removed disconnected SSE subscriber: {}", ex.getMessage());
            }
        }
    }

    @Scheduled(fixedDelay = 15000)
    public void sendKeepAlive() {
        if (emitters.isEmpty()) {
            return;
        }
        String payload = Instant.now().toString();
        for (SseEmitter emitter : emitters) {
            try {
                emitter.send(SseEmitter.event().name("HEARTBEAT").data(Map.of("timestamp", payload), MediaType.APPLICATION_JSON));
            } catch (Exception ex) {
                emitters.remove(emitter);
            }
        }
    }
}
