package com.postyard.dispatch.infrastructure.web;

import com.postyard.dispatch.application.port.in.DispatchBatchUseCase;
import com.postyard.dispatch.application.port.in.DispatchMessageUseCase;
import com.postyard.dispatch.application.port.in.DispatchMessageUseCase.DispatchResult;
import com.postyard.dispatch.application.port.in.QueryClusterStateUseCase;
import com.postyard.dispatch.application.port.in.QueryClusterStateUseCase.ClusterState;
import com.postyard.dispatch.application.port.in.QueryMessagesUseCase;
import com.postyard.dispatch.application.port.in.QueryMessagesUseCase.MessageDetail;
import com.postyard.dispatch.application.port.in.QueryMessagesUseCase.MessagePage;
import com.postyard.dispatch.application.port.in.ReplayDeadLetterUseCase;
import com.postyard.dispatch.domain.exception.IdempotencyKeyPayloadMismatchException;
import com.postyard.dispatch.domain.exception.InvalidReplayStateException;
import com.postyard.dispatch.domain.exception.MessageNotFoundException;
import com.postyard.dispatch.domain.model.AttemptOutcome;
import com.postyard.dispatch.domain.model.DeliveryAttempt;
import com.postyard.dispatch.domain.model.Message;
import com.postyard.dispatch.domain.model.MessageStatus;
import com.postyard.dispatch.domain.model.QueueMetrics;
import com.postyard.dispatch.domain.model.WorkerHeartbeat;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {MessageController.class, ClusterController.class})
@Import({CorrelationIdFilter.class, GlobalExceptionHandler.class})
class MessageControllerWebTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private DispatchMessageUseCase dispatchMessageUseCase;
    @MockitoBean
    private DispatchBatchUseCase dispatchBatchUseCase;
    @MockitoBean
    private QueryMessagesUseCase queryMessagesUseCase;
    @MockitoBean
    private ReplayDeadLetterUseCase replayDeadLetterUseCase;
    @MockitoBean
    private QueryClusterStateUseCase queryClusterStateUseCase;

    @Test
    void shouldAcceptValidDispatchAndPropagateCorrelationId() throws Exception {
        UUID id = UUID.randomUUID();
        Message message = Message.createNew(
                id, "trace-123", "idem-1", "dev@postyard.local", "Hello", "World", false, 3, Instant.now()
        );
        when(dispatchMessageUseCase.dispatch(any())).thenReturn(new DispatchResult(message, false));

        mockMvc.perform(post("/api/messages")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Correlation-ID", "trace-123")
                        .header("Idempotency-Key", "idem-1")
                        .content("""
                                {
                                  "recipient": "dev@postyard.local",
                                  "subject": "Hello",
                                  "body": "World",
                                  "simulateFailure": false
                                }
                                """))
                .andExpect(status().isAccepted())
                .andExpect(header().string("X-Correlation-ID", "trace-123"))
                .andExpect(jsonPath("$.id").value(id.toString()))
                .andExpect(jsonPath("$.status").value("QUEUED"));
    }

    @Test
    void shouldDispatchBatchListMessagesGetDetailReplayAndQueryCluster() throws Exception {
        Instant now = Instant.parse("2026-12-26T18:00:00Z");
        UUID id = UUID.randomUUID();
        Message message = Message.createNew(id, "corr-1", null, "ops@postyard.local", "Batch", "Body", false, 3, now);
        DeliveryAttempt attempt = new DeliveryAttempt(
                UUID.randomUUID(), id, 1, "worker-1", "corr-1", AttemptOutcome.SENT, null, 25L, now
        );

        when(dispatchBatchUseCase.dispatchBatch(any())).thenReturn(List.of(message));
        when(queryMessagesUseCase.listMessages(MessageStatus.QUEUED, 0, 20))
                .thenReturn(new MessagePage(List.of(message), 0, 20, 1L, 1));
        when(queryMessagesUseCase.getMessageDetail(id)).thenReturn(new MessageDetail(message, List.of(attempt)));
        when(replayDeadLetterUseCase.replay(eq(id), any())).thenReturn(message);
        when(queryClusterStateUseCase.getClusterState()).thenReturn(new ClusterState(
                List.of(new WorkerHeartbeat("worker-1", now, now, 10L)),
                new QueueMetrics(1, 0, 0, 10, 0, 1, 0, 0)
        ));

        mockMvc.perform(post("/api/messages/batch")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "recipient": "ops@postyard.local",
                                  "subject": "Batch",
                                  "body": "Body",
                                  "count": 1
                                }
                                """))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.count").value(1));

        mockMvc.perform(get("/api/messages").param("status", "QUEUED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].id").value(id.toString()));

        mockMvc.perform(get("/api/messages/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.attempts[0].attemptNumber").value(1));

        mockMvc.perform(post("/api/messages/{id}/replay", id))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("QUEUED"));

        mockMvc.perform(get("/api/workers"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.workers[0].hostname").value("worker-1"))
                .andExpect(jsonPath("$.metrics.sentCount").value(10));
    }

    @Test
    void shouldReturnProblemDetailOnValidationFailure() throws Exception {
        mockMvc.perform(post("/api/messages")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Correlation-ID", "trace-bad")
                        .content("""
                                {
                                  "recipient": "not-an-email",
                                  "subject": "",
                                  "body": ""
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.type").value("urn:postyard:error:validation-failed"))
                .andExpect(jsonPath("$.correlationId").value("trace-bad"))
                .andExpect(jsonPath("$.errors.recipient").exists());
    }

    @Test
    void shouldReturnProblemDetailOnNotFoundInvalidReplayAndOptimisticLock() throws Exception {
        UUID missingId = UUID.randomUUID();
        when(queryMessagesUseCase.getMessageDetail(missingId)).thenThrow(new MessageNotFoundException(missingId));

        mockMvc.perform(get("/api/messages/{id}", missingId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.type").value("urn:postyard:error:message-not-found"));

        UUID sentId = UUID.randomUUID();
        when(replayDeadLetterUseCase.replay(eq(sentId), any()))
                .thenThrow(new InvalidReplayStateException(sentId, MessageStatus.SENT));

        mockMvc.perform(post("/api/messages/{id}/replay", sentId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value("urn:postyard:error:invalid-replay-state"))
                .andExpect(jsonPath("$.currentStatus").value("SENT"));

        UUID lockedId = UUID.randomUUID();
        when(replayDeadLetterUseCase.replay(eq(lockedId), any()))
                .thenThrow(new ObjectOptimisticLockingFailureException("MessageJpaEntity", lockedId));

        mockMvc.perform(post("/api/messages/{id}/replay", lockedId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value("urn:postyard:error:optimistic-lock-conflict"));

        when(dispatchMessageUseCase.dispatch(any()))
                .thenThrow(new IdempotencyKeyPayloadMismatchException("idem-conflict"));

        mockMvc.perform(post("/api/messages")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Idempotency-Key", "idem-conflict")
                        .content("""
                                {
                                  "recipient": "other@postyard.local",
                                  "subject": "Different",
                                  "body": "Payload"
                                }
                                """))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.type").value("urn:postyard:error:idempotency-key-payload-mismatch"))
                .andExpect(jsonPath("$.idempotencyKey").value("idem-conflict"));

        String oversizedRecipient = "a".repeat(235) + "@example.com";
        mockMvc.perform(post("/api/messages/batch")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "recipient": "%s",
                                  "subject": "Batch",
                                  "body": "Body",
                                  "count": 10
                                }
                                """.formatted(oversizedRecipient)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.type").value("urn:postyard:error:validation-failed"));
    }
}
