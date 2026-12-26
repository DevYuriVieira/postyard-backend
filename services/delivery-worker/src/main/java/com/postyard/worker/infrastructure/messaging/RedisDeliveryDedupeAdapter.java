package com.postyard.worker.infrastructure.messaging;

import com.postyard.worker.application.port.out.DeliveryDedupePort;
import com.postyard.worker.application.service.WorkerStatsTracker;
import com.postyard.worker.infrastructure.config.WorkerProperties;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.UUID;

@Component
public class RedisDeliveryDedupeAdapter implements DeliveryDedupePort {

    private final StringRedisTemplate redisTemplate;
    private final WorkerStatsTracker statsTracker;
    private final String keyPrefix;
    private final Duration ttl;

    public RedisDeliveryDedupeAdapter(
            StringRedisTemplate redisTemplate,
            WorkerStatsTracker statsTracker,
            WorkerProperties properties
    ) {
        this.redisTemplate = redisTemplate;
        this.statsTracker = statsTracker;
        this.keyPrefix = properties.dedupeKeyPrefix();
        this.ttl = Duration.ofSeconds(properties.dedupeTtlSeconds());
    }

    @Override
    public boolean tryAcquire(UUID messageId, int attemptNumber) {
        String key = keyPrefix + messageId + ":" + attemptNumber;
        Boolean acquired = redisTemplate.opsForValue().setIfAbsent(key, statsTracker.workerId(), ttl);
        return Boolean.TRUE.equals(acquired);
    }
}
