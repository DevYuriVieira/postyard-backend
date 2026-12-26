package com.postyard.dispatch.infrastructure.web;

import com.postyard.dispatch.application.port.in.DispatchBatchUseCase;
import com.postyard.dispatch.application.port.in.DispatchMessageUseCase;
import com.postyard.dispatch.application.port.in.DispatchMessageUseCase.DispatchResult;
import com.postyard.dispatch.application.port.in.QueryMessagesUseCase;
import com.postyard.dispatch.application.port.in.ReplayDeadLetterUseCase;
import com.postyard.dispatch.domain.exception.InvalidReplayStateException;
import com.postyard.dispatch.domain.exception.MessageNotFoundException;
import com.postyard.dispatch.domain.model.Message;
import com.postyard.dispatch.domain.model.MessageStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = MessageController.class)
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
    void shouldReturnProblemDetailOnNotFoundAndInvalidReplay() throws Exception {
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
    }
}
