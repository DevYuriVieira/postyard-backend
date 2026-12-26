package com.postyard.worker.contract;

import com.postyard.worker.domain.model.DeliveryOutcome;
import com.postyard.worker.domain.model.DeliveryOutcomeType;
import com.postyard.worker.domain.model.DispatchJob;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class StreamPayloadContractTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void shouldDeserializeDispatchApiJobContract() {
        String apiPayloadJson = """
                {
                  "messageId": "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee",
                  "correlationId": "corr-contract-1",
                  "recipient": "ops@postyard.local",
                  "subject": "Contract Check",
                  "body": "Hello",
                  "simulateFailure": false,
                  "attemptNumber": 1,
                  "maxAttempts": 3,
                  "createdAt": "2026-12-26T16:00:00Z"
                }
                """;

        DispatchJob job = objectMapper.readValue(apiPayloadJson, DispatchJob.class);

        assertThat(job.messageId()).isEqualTo(UUID.fromString("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee"));
        assertThat(job.correlationId()).isEqualTo("corr-contract-1");
        assertThat(job.attemptNumber()).isEqualTo(1);
        assertThat(job.maxAttempts()).isEqualTo(3);
    }

    @Test
    void shouldSerializeDeliveryOutcomeMatchingDispatchApiContract() {
        UUID id = UUID.fromString("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee");
        Instant now = Instant.parse("2026-12-26T16:05:00Z");
        DeliveryOutcome outcome = new DeliveryOutcome(
                id, "corr-contract-1", "worker-1", DeliveryOutcomeType.RETRY_SCHEDULED,
                1, "SMTP 421", 42L, now.plusSeconds(5), now
        );

        String json = objectMapper.writeValueAsString(outcome);
        JsonNode root = objectMapper.readTree(json);

        assertThat(root.get("messageId").asString()).isEqualTo(id.toString());
        assertThat(root.get("correlationId").asString()).isEqualTo("corr-contract-1");
        assertThat(root.get("workerId").asString()).isEqualTo("worker-1");
        assertThat(root.get("outcomeType").asString()).isEqualTo("RETRY_SCHEDULED");
        assertThat(root.get("attemptNumber").asInt()).isEqualTo(1);
        assertThat(root.get("errorMessage").asString()).isEqualTo("SMTP 421");
        assertThat(root.get("durationMs").asLong()).isEqualTo(42L);
        assertThat(root.get("nextRetryAt").asString()).isEqualTo("2026-12-26T16:05:05Z");
        assertThat(root.get("occurredAt").asString()).isEqualTo("2026-12-26T16:05:00Z");
    }
}
