package com.postyard.worker.infrastructure.messaging;

import com.postyard.worker.application.port.out.OutcomeStreamPublisherPort;
import com.postyard.worker.domain.model.DeliveryOutcome;
import com.postyard.worker.infrastructure.config.WorkerProperties;
import org.springframework.data.redis.connection.RedisStreamCommands.TrimOptions;
import org.springframework.data.redis.connection.RedisStreamCommands.XAddOptions;
import org.springframework.data.redis.connection.stream.StreamRecords;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.util.Map;

@Component
public class RedisOutcomeStreamPublisherAdapter implements OutcomeStreamPublisherPort {

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final String outcomesStreamKey;
    private final XAddOptions trimOptions;

    public RedisOutcomeStreamPublisherAdapter(
            StringRedisTemplate redisTemplate,
            ObjectMapper objectMapper,
            WorkerProperties properties
    ) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
        this.outcomesStreamKey = properties.streams().outcomes();
        this.trimOptions = XAddOptions.trim(TrimOptions.maxLen(properties.streamMaxLen()).approximate());
    }

    @Override
    public void publish(DeliveryOutcome outcome) {
        String payloadJson = objectMapper.writeValueAsString(outcome);
        Map<String, String> fields = Map.of(
                "messageId", outcome.messageId().toString(),
                "correlationId", outcome.correlationId(),
                "workerId", outcome.workerId(),
                "payload", payloadJson
        );
        redisTemplate.opsForStream()
                .add(StreamRecords.string(fields).withStreamKey(outcomesStreamKey), trimOptions);
    }
}
