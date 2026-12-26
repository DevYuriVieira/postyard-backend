package com.postyard.dispatch.infrastructure.messaging;

import com.postyard.dispatch.application.port.in.RelayOutboxUseCase;
import com.postyard.dispatch.infrastructure.config.DispatchProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class OutboxRelayScheduler {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelayScheduler.class);

    private final RelayOutboxUseCase relayOutboxUseCase;
    private final DispatchProperties properties;

    public OutboxRelayScheduler(RelayOutboxUseCase relayOutboxUseCase, DispatchProperties properties) {
        this.relayOutboxUseCase = relayOutboxUseCase;
        this.properties = properties;
    }

    @Scheduled(fixedDelayString = "${postyard.dispatch.outbox-poll-interval-ms:250}")
    public void pollAndRelay() {
        try {
            int relayed = relayOutboxUseCase.relayPending(properties.outboxBatchSize());
            if (relayed > 0) {
                log.debug("Relayed {} outbox events to Redis job stream", relayed);
            }
        } catch (Exception ex) {
            log.warn("Outbox relay tick failed; unpublished rows remain queued for retry: {}", ex.getMessage());
        }
    }
}
