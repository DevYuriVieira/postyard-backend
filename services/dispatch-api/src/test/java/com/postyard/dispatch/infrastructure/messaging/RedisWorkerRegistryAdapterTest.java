package com.postyard.dispatch.infrastructure.messaging;

import com.postyard.dispatch.application.port.out.WorkerRegistryPort.StreamQueueStats;
import com.postyard.dispatch.domain.model.WorkerHeartbeat;
import com.postyard.dispatch.infrastructure.config.DispatchProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StreamOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RedisWorkerRegistryAdapterTest {

    @Mock
    private StringRedisTemplate redisTemplate;
    @Mock
    private HashOperations<String, Object, Object> hashOps;
    @Mock
    private StreamOperations<String, Object, Object> streamOps;
    @Mock
    private ZSetOperations<String, String> zSetOps;
    @Mock
    private Cursor<String> cursor;

    private RedisWorkerRegistryAdapter adapter;

    @BeforeEach
    void setUp() {
        DispatchProperties properties = new DispatchProperties(
                3, 250L, 50, 24, 200L, 50, 30000L, 10000L, 60000L, 200,
                new DispatchProperties.Streams("jobs", "outcomes", "dlq"),
                new DispatchProperties.Queues("retry"),
                new DispatchProperties.Groups("workers", "api"),
                "postyard:worker:"
        );
        adapter = new RedisWorkerRegistryAdapter(redisTemplate, properties);
    }

    @Test
    void shouldScanActiveWorkersAndSkipEmptyOrMalformedHashes() {
        Instant now = Instant.parse("2026-12-26T18:30:00Z");
        when(redisTemplate.scan(any(ScanOptions.class))).thenReturn(cursor);
        when(redisTemplate.opsForHash()).thenReturn(hashOps);
        when(cursor.hasNext()).thenReturn(true, true, true, false);
        when(cursor.next()).thenReturn("postyard:worker:w-2", "postyard:worker:empty", "postyard:worker:bad");
        when(hashOps.entries("postyard:worker:w-2")).thenReturn(Map.of(
                "hostname", "w-2",
                "startedAt", now.minusSeconds(20).toString(),
                "lastBeatAt", now.toString(),
                "processedCount", "12"
        ));
        when(hashOps.entries("postyard:worker:empty")).thenReturn(Map.of());
        when(hashOps.entries("postyard:worker:bad")).thenReturn(Map.of("processedCount", "not-a-number"));

        List<WorkerHeartbeat> workers = adapter.listActiveWorkers();

        assertThat(workers).hasSize(1);
        assertThat(workers.get(0).hostname()).isEqualTo("w-2");
        assertThat(workers.get(0).processedCount()).isEqualTo(12L);
    }

    @Test
    void shouldReturnZeroStatsWhenRedisIsUnavailable() {
        when(redisTemplate.opsForStream()).thenReturn(streamOps);
        when(redisTemplate.opsForZSet()).thenReturn(zSetOps);
        when(streamOps.size("jobs")).thenReturn(8L);
        when(zSetOps.size("retry")).thenReturn(2L);
        when(streamOps.size("dlq")).thenReturn(null);

        StreamQueueStats stats = adapter.readStreamStats();
        assertThat(stats).isEqualTo(new StreamQueueStats(8L, 2L, 0L));

        when(streamOps.size("jobs")).thenThrow(new RuntimeException("Redis down"));
        assertThat(adapter.readStreamStats()).isEqualTo(new StreamQueueStats(0L, 0L, 0L));
    }
}
