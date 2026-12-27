package com.postyard.dispatch.integration;

import com.postyard.dispatch.application.port.in.QueryMessagesUseCase;
import com.postyard.dispatch.application.port.in.QueryMessagesUseCase.MessageDetail;
import com.postyard.dispatch.application.port.in.RelayOutboxUseCase;
import com.postyard.dispatch.domain.model.DeliveryOutcomeEvent;
import com.postyard.dispatch.domain.model.DeliveryOutcomeType;
import com.postyard.dispatch.domain.model.MessageStatus;
import com.postyard.dispatch.infrastructure.messaging.OutboxRelayScheduler;
import com.postyard.dispatch.infrastructure.messaging.RedisOutcomeStreamConsumer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.connection.stream.StreamRecords;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "postyard.dispatch.outbox-poll-interval-ms=600000",
        "postyard.dispatch.outcome-poll-interval-ms=600000",
        "postyard.dispatch.outcome-initial-delay-ms=600000"
})
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class DispatchApiIntegrationTest {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(
            DockerImageName.parse("postgres:17-alpine")
    );

    @Container
    @SuppressWarnings("resource")
    static final GenericContainer<?> REDIS = new GenericContainer<>(
            DockerImageName.parse("redis:7-alpine")
    ).withExposedPorts(6379);

    @DynamicPropertySource
    static void registerProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
    }

    @MockitoBean
    private OutboxRelayScheduler outboxRelayScheduler;

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private RelayOutboxUseCase relayOutboxUseCase;
    @Autowired
    private RedisOutcomeStreamConsumer outcomeStreamConsumer;
    @Autowired
    private QueryMessagesUseCase queryMessagesUseCase;
    @Autowired
    private StringRedisTemplate redisTemplate;
    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void shouldPersistIdempotentOutboxRelayToRedisApplyOutcomesAndExposeClusterState() throws Exception {
        String idempotencyKey = "it-key-" + UUID.randomUUID();
        String body = """
                {
                  "recipient": "ops@postyard.local",
                  "subject": "Integration Proof",
                  "body": "Testing PostgreSQL 17 + Redis 7 Streams"
                }
                """;

        MvcResult first = mockMvc.perform(post("/api/messages")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Idempotency-Key", idempotencyKey)
                        .header("X-Correlation-ID", "corr-it-1")
                        .content(body))
                .andExpect(status().isAccepted())
                .andExpect(header().string("X-Correlation-ID", "corr-it-1"))
                .andReturn();

        UUID messageId = UUID.fromString(
                objectMapper.readTree(first.getResponse().getContentAsString()).get("id").asString()
        );

        MvcResult duplicate = mockMvc.perform(post("/api/messages")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Idempotency-Key", idempotencyKey)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Idempotency-Replayed", "true"))
                .andReturn();

        assertThat(objectMapper.readTree(duplicate.getResponse().getContentAsString()).get("id").asString())
                .isEqualTo(messageId.toString());

        mockMvc.perform(post("/api/messages")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Idempotency-Key", idempotencyKey)
                        .content("""
                                {
                                  "recipient": "different@postyard.local",
                                  "subject": "Integration Proof",
                                  "body": "Testing PostgreSQL 17 + Redis 7 Streams"
                                }
                                """))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.type").value("urn:postyard:error:idempotency-key-payload-mismatch"));

        assertThat(relayOutboxUseCase.relayPending(50)).isEqualTo(1);
        assertThat(redisTemplate.opsForStream().size("postyard:stream:jobs")).isGreaterThanOrEqualTo(1L);

        DeliveryOutcomeEvent sentOutcome = new DeliveryOutcomeEvent(
                messageId, "corr-it-1", "worker-it-1", DeliveryOutcomeType.SENT, 1, null, 19L, null, Instant.now()
        );
        DeliveryOutcomeEvent staleProcessing = new DeliveryOutcomeEvent(
                messageId, "corr-it-1", "worker-it-2", DeliveryOutcomeType.PROCESSING, 1, null, 0L, null, Instant.now()
        );

        pushOutcome(sentOutcome);
        pushOutcome(staleProcessing);
        outcomeStreamConsumer.pollOutcomes();

        MessageDetail detail = queryMessagesUseCase.getMessageDetail(messageId);
        assertThat(detail.message().getStatus()).isEqualTo(MessageStatus.SENT);
        assertThat(detail.message().getWorkerId()).isEqualTo("worker-it-1");
        assertThat(detail.attempts()).hasSize(1);

        Instant now = Instant.now();
        redisTemplate.opsForHash().putAll("postyard:worker:worker-it-1", Map.of(
                "hostname", "worker-it-1",
                "startedAt", now.minusSeconds(30).toString(),
                "lastBeatAt", now.toString(),
                "processedCount", "1"
        ));

        mockMvc.perform(get("/api/workers"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.workers[0].hostname").value("worker-it-1"))
                .andExpect(jsonPath("$.metrics.sentCount").value(1));

        mockMvc.perform(get("/api/messages").param("status", "SENT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].id").value(messageId.toString()));

        assertThat(relayOutboxUseCase.purgePublishedOlderThan(Duration.ZERO)).isGreaterThanOrEqualTo(1);
    }

    private void pushOutcome(DeliveryOutcomeEvent outcome) {
        redisTemplate.opsForStream().add(StreamRecords.string(Map.of(
                "messageId", outcome.messageId().toString(),
                "correlationId", outcome.correlationId(),
                "payload", objectMapper.writeValueAsString(outcome)
        )).withStreamKey("postyard:stream:outcomes"));
    }
}
