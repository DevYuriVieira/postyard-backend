package com.postyard.dispatch.infrastructure.messaging;

import com.postyard.dispatch.application.port.out.WorkerRegistryPort;
import com.postyard.dispatch.domain.model.WorkerHeartbeat;
import com.postyard.dispatch.infrastructure.config.DispatchProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

@Component
public class RedisWorkerRegistryAdapter implements WorkerRegistryPort {

    private static final Logger log = LoggerFactory.getLogger(RedisWorkerRegistryAdapter.class);

    private final StringRedisTemplate redisTemplate;
    private final DispatchProperties properties;

    public RedisWorkerRegistryAdapter(StringRedisTemplate redisTemplate, DispatchProperties properties) {
        this.redisTemplate = redisTemplate;
        this.properties = properties;
    }

    @Override
    public List<WorkerHeartbeat> listActiveWorkers() {
        List<WorkerHeartbeat> workers = new ArrayList<>();
        ScanOptions options = ScanOptions.scanOptions()
                .match(properties.workerKeyPrefix() + "*")
                .count(100)
                .build();

        try (Cursor<String> cursor = redisTemplate.scan(options)) {
            while (cursor.hasNext()) {
                String key = cursor.next();
                Map<Object, Object> entries = redisTemplate.opsForHash().entries(key);
                if (entries.isEmpty()) {
                    continue;
                }
                WorkerHeartbeat heartbeat = parseHeartbeat(key, entries);
                if (heartbeat != null) {
                    workers.add(heartbeat);
                }
            }
        } catch (Exception ex) {
            log.warn("Unable to read worker heartbeats from Redis: {}", ex.getMessage());
        }

        workers.sort(Comparator.comparing(WorkerHeartbeat::hostname));
        return List.copyOf(workers);
    }

    @Override
    public StreamQueueStats readStreamStats() {
        try {
            long jobsLen = safeStreamSize(properties.streams().jobs());
            long retrySize = safeZSetSize(properties.queues().retry());
            long dlqLen = safeStreamSize(properties.streams().dlq());
            return new StreamQueueStats(jobsLen, retrySize, dlqLen);
        } catch (Exception ex) {
            log.warn("Unable to read stream metrics from Redis: {}", ex.getMessage());
            return new StreamQueueStats(0L, 0L, 0L);
        }
    }

    private long safeStreamSize(String key) {
        Long size = redisTemplate.opsForStream().size(key);
        return size == null ? 0L : size;
    }

    private long safeZSetSize(String key) {
        Long size = redisTemplate.opsForZSet().size(key);
        return size == null ? 0L : size;
    }

    private WorkerHeartbeat parseHeartbeat(String key, Map<Object, Object> entries) {
        try {
            String hostname = getString(entries, "hostname", key.substring(properties.workerKeyPrefix().length()));
            Instant startedAt = Instant.parse(getString(entries, "startedAt", Instant.EPOCH.toString()));
            Instant lastBeatAt = Instant.parse(getString(entries, "lastBeatAt", startedAt.toString()));
            long processedCount = Long.parseLong(getString(entries, "processedCount", "0"));
            return new WorkerHeartbeat(hostname, startedAt, lastBeatAt, processedCount);
        } catch (Exception ex) {
            log.debug("Skipping malformed worker heartbeat key {}: {}", key, ex.getMessage());
            return null;
        }
    }

    private static String getString(Map<Object, Object> entries, String field, String fallback) {
        Object value = entries.get(field);
        return value == null ? fallback : value.toString();
    }
}
