package com.postyard.dispatch.infrastructure.messaging;

import com.postyard.dispatch.application.port.out.JobStreamPublisherPort;
import com.postyard.dispatch.domain.model.OutboxEvent;
import com.postyard.dispatch.infrastructure.config.DispatchProperties;
import org.springframework.data.redis.connection.stream.RecordId;
import org.springframework.data.redis.connection.stream.StreamRecords;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.util.Map;

@Component
public class RedisStreamJobPublisherAdapter implements JobStreamPublisherPort {

    private final StringRedisTemplate redisTemplate;
    private final String jobsStreamKey;

    public RedisStreamJobPublisherAdapter(
            StringRedisTemplate redisTemplate,
            DispatchProperties properties
    ) {
        this.redisTemplate = redisTemplate;
        this.jobsStreamKey = properties.streams().jobs();
    }

    @Override
    public String publish(OutboxEvent event) {
        Map<String, String> fields = Map.of(
                "eventId", event.id().toString(),
                "messageId", event.aggregateId().toString(),
                "correlationId", event.correlationId(),
                "payload", event.payloadJson()
        );
        RecordId recordId = redisTemplate.opsForStream()
                .add(StreamRecords.string(fields).withStreamKey(jobsStreamKey));
        if (recordId == null) {
            throw new IllegalStateException("Redis XADD returned null record ID for outbox event " + event.id());
        }
        return recordId.getValue();
    }
}
