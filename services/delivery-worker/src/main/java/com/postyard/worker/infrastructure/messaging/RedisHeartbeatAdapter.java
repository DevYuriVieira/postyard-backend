package com.postyard.worker.infrastructure.messaging;

import com.postyard.worker.application.port.out.HeartbeatPort;
import com.postyard.worker.infrastructure.config.WorkerProperties;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;

@Component
public class RedisHeartbeatAdapter implements HeartbeatPort {

    private final StringRedisTemplate redisTemplate;
    private final String keyPrefix;
    private final Duration ttl;

    public RedisHeartbeatAdapter(StringRedisTemplate redisTemplate, WorkerProperties properties) {
        this.redisTemplate = redisTemplate;
        this.keyPrefix = properties.workerKeyPrefix();
        this.ttl = Duration.ofSeconds(properties.heartbeatTtlSeconds());
    }

    @Override
    public void publish(String hostname, Instant startedAt, Instant lastBeatAt, long processedCount) {
        String key = keyPrefix + hostname;
        redisTemplate.opsForHash().putAll(key, Map.of(
                "hostname", hostname,
                "startedAt", startedAt.toString(),
                "lastBeatAt", lastBeatAt.toString(),
                "processedCount", String.valueOf(processedCount)
        ));
        redisTemplate.expire(key, ttl);
    }

    @Override
    public void remove(String hostname) {
        redisTemplate.delete(keyPrefix + hostname);
    }
}
