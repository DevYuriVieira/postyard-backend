package com.postyard.dispatch.infrastructure.messaging;

import com.postyard.dispatch.application.port.in.ApplyDeliveryOutcomeUseCase;
import com.postyard.dispatch.domain.model.DeliveryOutcomeEvent;
import com.postyard.dispatch.domain.model.DeliveryOutcomeType;
import com.postyard.dispatch.infrastructure.config.DispatchProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Range;
import org.springframework.data.redis.connection.stream.Consumer;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.connection.stream.PendingMessages;
import org.springframework.data.redis.connection.stream.RecordId;
import org.springframework.data.redis.connection.stream.StreamOffset;
import org.springframework.data.redis.connection.stream.StreamReadOptions;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StreamOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RedisOutcomeStreamConsumerTest {

    @Mock
    private StringRedisTemplate redisTemplate;
    @Mock
    private StreamOperations<String, Object, Object> streamOps;
    @Mock
    private ApplyDeliveryOutcomeUseCase applyUseCase;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private RedisOutcomeStreamConsumer consumer;

    @BeforeEach
    void setUp() {
        DispatchProperties properties = new DispatchProperties(
                3, 250L, 50, 24, 200L, 50, 30000L, 10000L, 60000L, 200,
                new DispatchProperties.Streams("jobs", "outcomes", "dlq"),
                new DispatchProperties.Queues("retry"),
                new DispatchProperties.Groups("workers", "api"),
                "worker:"
        );
        lenient().when(redisTemplate.opsForStream()).thenReturn(streamOps);
        lenient().when(redisTemplate.execute(any(RedisCallback.class))).thenReturn("OK");
        lenient().when(streamOps.pending(eq("outcomes"), eq("api"), any(Range.class), anyLong()))
                .thenReturn(new PendingMessages("api", Range.unbounded(), List.of()));
        consumer = new RedisOutcomeStreamConsumer(redisTemplate, applyUseCase, objectMapper, properties);
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldDropMissingAndUnparseablePayloadsWithAckWhileKeepingTransientFailuresPending() {
        RecordId missingId = RecordId.of("1-0");
        RecordId poisonId = RecordId.of("2-0");
        RecordId dbFailId = RecordId.of("3-0");

        DeliveryOutcomeEvent validEvent = new DeliveryOutcomeEvent(
                UUID.randomUUID(), "corr-db-err", "w-1", DeliveryOutcomeType.SENT, 1, null, 15L, null, Instant.now()
        );

        MapRecord<String, Object, Object> missingPayload = MapRecord.create("outcomes", Map.<Object, Object>of("correlationId", "c1"))
                .withId(missingId);
        MapRecord<String, Object, Object> poisonPayload = MapRecord.create("outcomes", Map.<Object, Object>of("payload", "{not-json"))
                .withId(poisonId);
        MapRecord<String, Object, Object> dbFailPayload = MapRecord.create(
                "outcomes",
                Map.<Object, Object>of("payload", objectMapper.writeValueAsString(validEvent), "correlationId", "corr-db-err")
        ).withId(dbFailId);

        when(streamOps.read(any(Consumer.class), any(StreamReadOptions.class), any(StreamOffset.class)))
                .thenReturn(List.of(missingPayload, poisonPayload, dbFailPayload));
        doThrow(new RuntimeException("Transient PostgreSQL lock")).when(applyUseCase).apply(validEvent);

        consumer.pollOutcomes();

        verify(streamOps).acknowledge("outcomes", "api", missingId);
        verify(streamOps).acknowledge("outcomes", "api", poisonId);
        verify(streamOps, never()).acknowledge("outcomes", "api", dbFailId);
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldIgnoreBusyGroupAndStopPollingAfterShutdown() {
        when(redisTemplate.execute(any(RedisCallback.class)))
                .thenThrow(new RuntimeException("BUSYGROUP Consumer Group name already exists"));
        when(streamOps.read(any(Consumer.class), any(StreamReadOptions.class), any(StreamOffset.class)))
                .thenReturn(List.of());
        when(streamOps.pending(eq("outcomes"), any(Consumer.class), any(Range.class), eq(1L)))
                .thenReturn(new PendingMessages("api", Range.unbounded(), List.of()));

        consumer.pollOutcomes();
        consumer.shutdown();
        consumer.pollOutcomes();

        verify(streamOps).read(any(Consumer.class), any(StreamReadOptions.class), any(StreamOffset.class));
        verify(streamOps).deleteConsumer(eq("outcomes"), any(Consumer.class));
    }
}
