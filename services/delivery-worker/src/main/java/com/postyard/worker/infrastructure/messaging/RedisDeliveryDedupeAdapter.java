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
    public boolean isAlreadySent(UUID messageId, int attemptNumber) {
        return Boolean.TRUE.equals(redisTemplate.hasKey(buildKey(messageId, attemptNumber)));
    }

    @Override
    public void markSent(UUID messageId, int attemptNumber) {
        redisTemplate.opsForValue().set(buildKey(messageId, attemptNumber), statsTracker.workerId(), ttl);
    }

    private String buildKey(UUID messageId, int attemptNumber) {
        return keyPrefix + messageId + ":" + attemptNumber;
    }
}
