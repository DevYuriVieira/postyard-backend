package com.postyard.worker.infrastructure.messaging;

import com.postyard.worker.application.service.WorkerStatsTracker;
import com.postyard.worker.domain.model.ClaimedJobRecord;
import com.postyard.worker.domain.model.DispatchJob;
import com.postyard.worker.infrastructure.config.WorkerProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Range;
import org.springframework.data.redis.connection.RedisStreamCommands.XAddOptions;
import org.springframework.data.redis.connection.stream.Consumer;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.connection.stream.PendingMessage;
import org.springframework.data.redis.connection.stream.PendingMessages;
import org.springframework.data.redis.connection.stream.RecordId;
import org.springframework.data.redis.connection.stream.StreamOffset;
import org.springframework.data.redis.connection.stream.StreamReadOptions;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StreamOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RedisJobStreamAdapterTest {

    @Mock
    private StringRedisTemplate redisTemplate;
    @Mock
    private StreamOperations<String, Object, Object> streamOps;
    @Mock
    private ZSetOperations<String, String> zSetOps;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private RedisJobStreamAdapter adapter;

    @BeforeEach
    void setUp() {
        WorkerProperties properties = new WorkerProperties(
                "noreply@postyard.local", 3, 30000L, 1000L, 10, 5000L, 1000L, 50,
                3000L, 10L, 300L, 15000L, 1000L, 30000L, 10000L, 5000L,
                new WorkerProperties.Streams("jobs", "outcomes", "dlq"),
                new WorkerProperties.Queues("retry"),
                new WorkerProperties.Groups("workers"),
                "dedupe:", "worker:"
        );
        lenient().when(redisTemplate.opsForStream()).thenReturn(streamOps);
        lenient().when(redisTemplate.opsForZSet()).thenReturn(zSetOps);
        lenient().when(redisTemplate.execute(any(RedisCallback.class))).thenReturn("OK");
        adapter = new RedisJobStreamAdapter(
                redisTemplate, objectMapper, new WorkerStatsTracker("worker-u1", Instant.now()), properties
        );
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldAcknowledgeAndSkipMalformedAndUnparseableJobRecords() {
        RecordId missingId = RecordId.of("1-0");
        RecordId corruptId = RecordId.of("2-0");
        RecordId validId = RecordId.of("3-0");
        DispatchJob validJob = new DispatchJob(
                UUID.randomUUID(), "corr-ok", "u@postyard.local", "Hi", "Body", false, 1, 3, Instant.now()
        );

        MapRecord<String, Object, Object> missing = MapRecord.create("jobs", Map.<Object, Object>of("other", "x")).withId(missingId);
        MapRecord<String, Object, Object> corrupt = MapRecord.create("jobs", Map.<Object, Object>of("payload", "{bad")).withId(corruptId);
        MapRecord<String, Object, Object> valid = MapRecord.create(
                "jobs", Map.<Object, Object>of("payload", objectMapper.writeValueAsString(validJob))
        ).withId(validId);

        when(streamOps.read(any(Consumer.class), any(StreamReadOptions.class), any(StreamOffset.class)))
                .thenReturn(List.of(missing, corrupt, valid));

        List<ClaimedJobRecord> decoded = adapter.readNewJobs(10, Duration.ofMillis(100));

        assertThat(decoded).hasSize(1);
        assertThat(decoded.get(0).streamRecordId()).isEqualTo("3-0");
        verify(streamOps).acknowledge("jobs", "workers", missingId);
        verify(streamOps).acknowledge("jobs", "workers", corruptId);
        verify(streamOps, never()).acknowledge("jobs", "workers", validId);
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldSkipPromotionWhenAnotherWorkerWinsAtomicZrem() {
        DispatchJob job = new DispatchJob(
                UUID.randomUUID(), "corr-zrem", "u@postyard.local", "Retry", "Body", false, 2, 3, Instant.now()
        );
        String validJson = objectMapper.writeValueAsString(job);
        String corruptJson = "{not-valid-json";

        when(zSetOps.rangeByScore(eq("retry"), eq(0.0), anyDouble(), eq(0L), eq(10L)))
                .thenReturn(Set.of(validJson, corruptJson));
        when(zSetOps.remove("retry", validJson)).thenReturn(0L);
        when(zSetOps.remove("retry", corruptJson)).thenReturn(1L);

        int promoted = adapter.promoteDueRetries(Instant.now(), 10);

        assertThat(promoted).isZero();
        verify(streamOps, never()).add(any(MapRecord.class), any(XAddOptions.class));
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldDeregisterConsumerOnlyWhenPelIsEmpty() {
        when(streamOps.read(any(Consumer.class), any(StreamReadOptions.class), any(StreamOffset.class)))
                .thenReturn(List.of());
        adapter.readNewJobs(1, Duration.ofMillis(10));

        PendingMessage inFlight = new PendingMessage(
                RecordId.of("9-0"), Consumer.from("workers", "worker-u1"), Duration.ofMillis(50), 1L
        );
        when(streamOps.pending(eq("jobs"), any(Consumer.class), any(Range.class), eq(1L)))
                .thenReturn(new PendingMessages("workers", Range.unbounded(), List.of(inFlight)))
                .thenReturn(new PendingMessages("workers", Range.unbounded(), List.of()));

        adapter.deregisterConsumerIfIdle();
        verify(streamOps, never()).deleteConsumer(eq("jobs"), any(Consumer.class));

        adapter.deregisterConsumerIfIdle();
        verify(streamOps).deleteConsumer(eq("jobs"), any(Consumer.class));
    }
}
