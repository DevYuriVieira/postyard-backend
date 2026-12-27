package com.postyard.dispatch.infrastructure.messaging;

import com.postyard.dispatch.application.port.in.ApplyDeliveryOutcomeUseCase;
import com.postyard.dispatch.domain.model.DeliveryOutcomeEvent;
import com.postyard.dispatch.infrastructure.config.DispatchProperties;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.data.domain.Range;
import org.springframework.data.redis.connection.stream.Consumer;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.connection.stream.PendingMessage;
import org.springframework.data.redis.connection.stream.PendingMessages;
import org.springframework.data.redis.connection.stream.ReadOffset;
import org.springframework.data.redis.connection.stream.RecordId;
import org.springframework.data.redis.connection.stream.StreamOffset;
import org.springframework.data.redis.connection.stream.StreamReadOptions;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StreamOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

@Component
public class RedisOutcomeStreamConsumer {

    private static final Logger log = LoggerFactory.getLogger(RedisOutcomeStreamConsumer.class);

    private final StringRedisTemplate redisTemplate;
    private final ApplyDeliveryOutcomeUseCase applyDeliveryOutcomeUseCase;
    private final ObjectMapper objectMapper;
    private final DispatchProperties properties;
    private final String consumerName;
    private final AtomicBoolean groupInitialized = new AtomicBoolean(false);
    private final AtomicBoolean running = new AtomicBoolean(true);

    public RedisOutcomeStreamConsumer(
            StringRedisTemplate redisTemplate,
            ApplyDeliveryOutcomeUseCase applyDeliveryOutcomeUseCase,
            ObjectMapper objectMapper,
            DispatchProperties properties
    ) {
        this.redisTemplate = redisTemplate;
        this.applyDeliveryOutcomeUseCase = applyDeliveryOutcomeUseCase;
        this.objectMapper = objectMapper;
        this.properties = properties;
        String host = System.getenv("HOSTNAME");
        this.consumerName = "dispatch-api-" + (host != null && !host.isBlank() ? host : UUID.randomUUID());
    }

    @Scheduled(
            fixedDelayString = "${postyard.dispatch.outcome-poll-interval-ms:200}",
            initialDelayString = "${postyard.dispatch.outcome-initial-delay-ms:0}"
    )
    public synchronized void pollOutcomes() {
        if (!running.get()) {
            return;
        }
        try {
            ensureConsumerGroup();
            consumeBatch(readNewRecords());
            consumeBatch(reclaimIdlePendingRecords());
        } catch (Exception ex) {
            log.warn("Outcome stream poll failed; entries remain pending for recovery: {}", ex.getMessage());
        }
    }

    @PreDestroy
    public void shutdown() {
        running.set(false);
        synchronized (this) {
            if (!groupInitialized.get()) {
                return;
            }
            try {
                StreamOperations<String, Object, Object> ops = redisTemplate.opsForStream();
                String streamKey = properties.streams().outcomes();
                Consumer consumer = Consumer.from(properties.groups().api(), consumerName);
                PendingMessages pending = ops.pending(streamKey, consumer, Range.unbounded(), 1L);
                if (pending == null || pending.isEmpty()) {
                    ops.deleteConsumer(streamKey, consumer);
                }
            } catch (Exception ex) {
                log.debug("Could not deregister outcome stream consumer during shutdown: {}", ex.getMessage());
            }
        }
    }

    private void ensureConsumerGroup() {
        if (groupInitialized.get()) {
            return;
        }
        String streamKey = properties.streams().outcomes();
        String groupName = properties.groups().api();
        try {
            // Pass mkstream=true so initialization succeeds even on a fresh Redis instance before first XADD.
            redisTemplate.execute((RedisCallback<String>) connection ->
                    connection.streamCommands().xGroupCreate(
                            streamKey.getBytes(StandardCharsets.UTF_8),
                            groupName,
                            ReadOffset.from("0-0"),
                            true
                    ));
        } catch (Exception ex) {
            String message = extractRootMessage(ex);
            if (!message.contains("BUSYGROUP")) {
                throw ex;
            }
        }
        groupInitialized.set(true);
    }

    @SuppressWarnings("unchecked")
    private List<MapRecord<String, Object, Object>> readNewRecords() {
        StreamOperations<String, Object, Object> ops = redisTemplate.opsForStream();
        List<MapRecord<String, Object, Object>> records = ops.read(
                Consumer.from(properties.groups().api(), consumerName),
                StreamReadOptions.empty().count(properties.outcomeBatchSize()),
                StreamOffset.create(properties.streams().outcomes(), ReadOffset.lastConsumed())
        );
        return records == null ? List.of() : records;
    }

    private List<MapRecord<String, Object, Object>> reclaimIdlePendingRecords() {
        StreamOperations<String, Object, Object> ops = redisTemplate.opsForStream();
        String streamKey = properties.streams().outcomes();
        String groupName = properties.groups().api();
        Duration minIdle = Duration.ofMillis(properties.outcomeClaimIdleMs());

        PendingMessages pending = ops.pending(streamKey, groupName, Range.unbounded(), properties.outcomeBatchSize());
        if (pending == null || pending.isEmpty()) {
            return List.of();
        }

        RecordId[] staleIds = pending.stream()
                .filter(item -> item.getElapsedTimeSinceLastDelivery().compareTo(minIdle) >= 0)
                .map(PendingMessage::getId)
                .toArray(RecordId[]::new);
        if (staleIds.length == 0) {
            return List.of();
        }

        List<MapRecord<String, Object, Object>> claimed = ops.claim(streamKey, groupName, consumerName, minIdle, staleIds);
        return claimed == null ? List.of() : claimed;
    }

    private void consumeBatch(List<MapRecord<String, Object, Object>> records) {
        String streamKey = properties.streams().outcomes();
        String groupName = properties.groups().api();

        for (MapRecord<String, Object, Object> record : records) {
            Object rawPayload = record.getValue().get("payload");
            Object rawCorrelationId = record.getValue().get("correlationId");
            if (rawCorrelationId != null) {
                MDC.put("correlationId", rawCorrelationId.toString());
            }
            try {
                if (rawPayload == null) {
                    log.error("Dropping malformed outcome record {} without payload", record.getId());
                    redisTemplate.opsForStream().acknowledge(streamKey, groupName, record.getId());
                    continue;
                }
                DeliveryOutcomeEvent event = objectMapper.readValue(rawPayload.toString(), DeliveryOutcomeEvent.class);
                MDC.put("correlationId", event.correlationId());
                applyDeliveryOutcomeUseCase.apply(event);
                // XACK strictly after PostgreSQL transaction commits for durable at-least-once state sync.
                redisTemplate.opsForStream().acknowledge(streamKey, groupName, record.getId());
            } catch (JacksonException | IllegalArgumentException ex) {
                log.error("Dropping unparseable outcome record {}: {}", record.getId(), ex.getMessage());
                redisTemplate.opsForStream().acknowledge(streamKey, groupName, record.getId());
            } catch (Exception ex) {
                log.warn("Failed to apply outcome record {}; keeping pending for retry: {}", record.getId(), ex.getMessage());
            } finally {
                MDC.remove("correlationId");
            }
        }
    }

    private static String extractRootMessage(Throwable throwable) {
        Throwable cursor = throwable;
        StringBuilder builder = new StringBuilder();
        while (cursor != null) {
            if (cursor.getMessage() != null) {
                builder.append(cursor.getMessage()).append(' ');
            }
            cursor = cursor.getCause();
        }
        return builder.toString();
    }
}
