package com.postyard.dispatch.contract;

import com.postyard.dispatch.domain.model.DeliveryOutcomeEvent;
import com.postyard.dispatch.domain.model.DeliveryOutcomeType;
import com.postyard.dispatch.domain.model.DispatchJobPayload;
import com.postyard.dispatch.domain.model.Message;
import com.postyard.dispatch.infrastructure.messaging.JacksonJobPayloadSerializer;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class DispatchStreamContractTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final JacksonJobPayloadSerializer serializer = new JacksonJobPayloadSerializer(objectMapper);

    @Test
    void shouldSerializeDispatchJobMatchingWorkerWireContract() {
        UUID id = UUID.fromString("11111111-2222-3333-4444-555555555555");
        Instant now = Instant.parse("2026-12-26T16:30:00Z");
        Message message = Message.createNew(
                id, "corr-wire-1", "idem-1", "ops@postyard.local", "Deploy", "Body", false, 3, now
        );

        String json = serializer.serialize(DispatchJobPayload.fromMessage(message));
        JsonNode root = objectMapper.readTree(json);

        assertThat(root.get("messageId").asString()).isEqualTo(id.toString());
        assertThat(root.get("correlationId").asString()).isEqualTo("corr-wire-1");
        assertThat(root.get("recipient").asString()).isEqualTo("ops@postyard.local");
        assertThat(root.get("subject").asString()).isEqualTo("Deploy");
        assertThat(root.get("body").asString()).isEqualTo("Body");
        assertThat(root.get("simulateFailure").asBoolean()).isFalse();
        assertThat(root.get("attemptNumber").asInt()).isEqualTo(1);
        assertThat(root.get("maxAttempts").asInt()).isEqualTo(3);
        assertThat(root.get("createdAt").asString()).isEqualTo("2026-12-26T16:30:00Z");
    }

    @Test
    void shouldDeserializeWorkerOutcomeWireContract() {
        String workerOutcomeJson = """
                {
                  "messageId": "11111111-2222-3333-4444-555555555555",
                  "correlationId": "corr-wire-1",
                  "workerId": "worker-node-2",
                  "outcomeType": "SENT",
                  "attemptNumber": 1,
                  "errorMessage": null,
                  "durationMs": 28,
                  "nextRetryAt": null,
                  "occurredAt": "2026-12-26T16:30:02Z"
                }
                """;

        DeliveryOutcomeEvent event = objectMapper.readValue(workerOutcomeJson, DeliveryOutcomeEvent.class);

        assertThat(event.messageId()).isEqualTo(UUID.fromString("11111111-2222-3333-4444-555555555555"));
        assertThat(event.workerId()).isEqualTo("worker-node-2");
        assertThat(event.outcomeType()).isEqualTo(DeliveryOutcomeType.SENT);
        assertThat(event.attemptNumber()).isEqualTo(1);
        assertThat(event.durationMs()).isEqualTo(28L);
    }
}
