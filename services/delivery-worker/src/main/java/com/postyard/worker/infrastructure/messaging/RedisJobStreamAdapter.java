package com.postyard.worker.infrastructure.messaging;

import com.postyard.worker.application.port.out.JobStreamPort;
import com.postyard.worker.application.service.WorkerStatsTracker;
import com.postyard.worker.domain.model.ClaimedJobRecord;
import com.postyard.worker.domain.model.DispatchJob;
import com.postyard.worker.infrastructure.config.WorkerProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Range;
import org.springframework.data.redis.connection.RedisStreamCommands.TrimOptions;
import org.springframework.data.redis.connection.RedisStreamCommands.XAddOptions;
import org.springframework.data.redis.connection.stream.Consumer;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.connection.stream.PendingMessage;
import org.springframework.data.redis.connection.stream.PendingMessages;
import org.springframework.data.redis.connection.stream.ReadOffset;
import org.springframework.data.redis.connection.stream.RecordId;
import org.springframework.data.redis.connection.stream.StreamOffset;
import org.springframework.data.redis.connection.stream.StreamReadOptions;
import org.springframework.data.redis.connection.stream.StreamRecords;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StreamOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

@Component
public class RedisJobStreamAdapter implements JobStreamPort {

    private static final Logger log = LoggerFactory.getLogger(RedisJobStreamAdapter.class);

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final WorkerStatsTracker statsTracker;
    private final WorkerProperties properties;
    private final XAddOptions jobsTrimOptions;
    private final XAddOptions dlqTrimOptions;
    private final AtomicBoolean groupInitialized = new AtomicBoolean(false);

    public RedisJobStreamAdapter(
            StringRedisTemplate redisTemplate,
            ObjectMapper objectMapper,
            WorkerStatsTracker statsTracker,
            WorkerProperties properties
    ) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
        this.statsTracker = statsTracker;
        this.properties = properties;
        this.jobsTrimOptions = XAddOptions.trim(TrimOptions.maxLen(properties.streamMaxLen()).approximate());
        this.dlqTrimOptions = XAddOptions.trim(TrimOptions.maxLen(properties.dlqMaxLen()).approximate());
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<ClaimedJobRecord> readNewJobs(int batchSize, Duration blockTimeout) {
        ensureConsumerGroup();
        StreamOperations<String, Object, Object> ops = redisTemplate.opsForStream();
        List<MapRecord<String, Object, Object>> records = ops.read(
                Consumer.from(properties.groups().workers(), statsTracker.workerId()),
                StreamReadOptions.empty().count(batchSize).block(blockTimeout),
                StreamOffset.create(properties.streams().jobs(), ReadOffset.lastConsumed())
        );
        return decodeRecords(records);
    }

    @Override
    public List<ClaimedJobRecord> reclaimOrphanJobs(Duration minIdle, int batchSize) {
        ensureConsumerGroup();
        StreamOperations<String, Object, Object> ops = redisTemplate.opsForStream();
        String streamKey = properties.streams().jobs();
        String groupName = properties.groups().workers();

        long scanLimit = Math.max((long) batchSize * 5L, 50L);
        PendingMessages pending = ops.pending(streamKey, groupName, Range.unbounded(), scanLimit);
        if (pending == null || pending.isEmpty()) {
            return List.of();
        }

        RecordId[] staleIds = pending.stream()
                .filter(item -> item.getElapsedTimeSinceLastDelivery().compareTo(minIdle) >= 0)
                .limit(batchSize)
                .map(PendingMessage::getId)
                .toArray(RecordId[]::new);
        if (staleIds.length == 0) {
            return List.of();
        }

        List<MapRecord<String, Object, Object>> claimed = ops.claim(
                streamKey, groupName, statsTracker.workerId(), minIdle, staleIds
        );
        if (claimed != null && !claimed.isEmpty()) {
            log.info("Reclaimed {} orphan job(s) idle >= {}ms", claimed.size(), minIdle.toMillis());
        }
        return decodeRecords(claimed);
    }

    @Override
    public void acknowledge(String recordId) {
        redisTemplate.opsForStream().acknowledge(
                properties.streams().jobs(),
                properties.groups().workers(),
                RecordId.of(recordId)
        );
    }

    @Override
    public void enqueueRetry(DispatchJob nextJob, Instant dueAt) {
        String payloadJson = objectMapper.writeValueAsString(nextJob);
        redisTemplate.opsForZSet().add(
                properties.queues().retry(),
                payloadJson,
                (double) dueAt.toEpochMilli()
        );
    }

    @Override
    public int promoteDueRetries(Instant now, int batchSize) {
        String retryKey = properties.queues().retry();
        Set<String> duePayloads = redisTemplate.opsForZSet().rangeByScore(
                retryKey,
                0.0,
                (double) now.toEpochMilli(),
                0L,
                batchSize
        );
        if (duePayloads == null || duePayloads.isEmpty()) {
            return 0;
        }

        int promoted = 0;
        for (String payloadJson : duePayloads) {
            // Atomic ZREM claims sole promotion ownership across horizontally scaled workers.
            Long removed = redisTemplate.opsForZSet().remove(retryKey, payloadJson);
            if (removed == null || removed == 0L) {
                continue;
            }
            try {
                DispatchJob job = objectMapper.readValue(payloadJson, DispatchJob.class);
                Map<String, String> fields = Map.of(
                        "messageId", job.messageId().toString(),
                        "correlationId", job.correlationId(),
                        "payload", payloadJson
                );
                redisTemplate.opsForStream()
                        .add(StreamRecords.string(fields).withStreamKey(properties.streams().jobs()), jobsTrimOptions);
                promoted++;
            } catch (JacksonException ex) {
                log.error("Dropping unparseable retry payload: {}", ex.getMessage());
            }
        }
        return promoted;
    }

    @Override
    public void publishToDeadLetter(DispatchJob job, String workerId, String errorMessage) {
        String payloadJson = objectMapper.writeValueAsString(job);
        Map<String, String> fields = Map.of(
                "messageId", job.messageId().toString(),
                "correlationId", job.correlationId(),
                "workerId", workerId,
                "errorMessage", errorMessage,
                "payload", payloadJson
        );
        redisTemplate.opsForStream()
                .add(StreamRecords.string(fields).withStreamKey(properties.streams().dlq()), dlqTrimOptions);
    }

    @Override
    public void deregisterConsumerIfIdle() {
        if (!groupInitialized.get()) {
            return;
        }
        StreamOperations<String, Object, Object> ops = redisTemplate.opsForStream();
        String streamKey = properties.streams().jobs();
        Consumer consumer = Consumer.from(properties.groups().workers(), statsTracker.workerId());
        PendingMessages pending = ops.pending(streamKey, consumer, Range.unbounded(), 1L);
        if (pending == null || pending.isEmpty()) {
            ops.deleteConsumer(streamKey, consumer);
        }
    }

    private void ensureConsumerGroup() {
        if (groupInitialized.get()) {
            return;
        }
        try {
            // Pass mkstream=true so worker startup succeeds on an empty Redis before any job is published.
            redisTemplate.execute((RedisCallback<String>) connection ->
                    connection.streamCommands().xGroupCreate(
                            properties.streams().jobs().getBytes(StandardCharsets.UTF_8),
                            properties.groups().workers(),
                            ReadOffset.from("0-0"),
                            true
                    ));
        } catch (Exception ex) {
            if (!extractRootMessage(ex).contains("BUSYGROUP")) {
                throw ex;
            }
        }
        groupInitialized.set(true);
    }

    private List<ClaimedJobRecord> decodeRecords(List<MapRecord<String, Object, Object>> records) {
        if (records == null || records.isEmpty()) {
            return List.of();
        }
        List<ClaimedJobRecord> result = new ArrayList<>(records.size());
        for (MapRecord<String, Object, Object> record : records) {
            Object rawPayload = record.getValue().get("payload");
            if (rawPayload == null) {
                log.error("Dropping malformed job record {} without payload", record.getId());
                acknowledge(record.getId().getValue());
                continue;
            }
            try {
                DispatchJob job = objectMapper.readValue(rawPayload.toString(), DispatchJob.class);
                result.add(new ClaimedJobRecord(record.getId().getValue(), job));
            } catch (JacksonException | IllegalArgumentException ex) {
                log.error("Dropping unparseable job record {}: {}", record.getId(), ex.getMessage());
                acknowledge(record.getId().getValue());
            }
        }
        return result;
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
