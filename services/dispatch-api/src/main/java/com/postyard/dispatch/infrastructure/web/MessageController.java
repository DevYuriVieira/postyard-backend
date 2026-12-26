package com.postyard.dispatch.infrastructure.web;

import com.postyard.dispatch.application.port.in.DispatchBatchUseCase;
import com.postyard.dispatch.application.port.in.DispatchBatchUseCase.DispatchBatchCommand;
import com.postyard.dispatch.application.port.in.DispatchMessageUseCase;
import com.postyard.dispatch.application.port.in.DispatchMessageUseCase.DispatchMessageCommand;
import com.postyard.dispatch.application.port.in.DispatchMessageUseCase.DispatchResult;
import com.postyard.dispatch.application.port.in.QueryMessagesUseCase;
import com.postyard.dispatch.application.port.in.ReplayDeadLetterUseCase;
import com.postyard.dispatch.domain.model.Message;
import com.postyard.dispatch.domain.model.MessageStatus;
import com.postyard.dispatch.infrastructure.web.dto.BatchDispatchResponse;
import com.postyard.dispatch.infrastructure.web.dto.CreateBatchRequest;
import com.postyard.dispatch.infrastructure.web.dto.CreateMessageRequest;
import com.postyard.dispatch.infrastructure.web.dto.MessageDetailResponse;
import com.postyard.dispatch.infrastructure.web.dto.MessagePageResponse;
import com.postyard.dispatch.infrastructure.web.dto.MessageResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/messages")
public class MessageController {

    private final DispatchMessageUseCase dispatchMessageUseCase;
    private final DispatchBatchUseCase dispatchBatchUseCase;
    private final QueryMessagesUseCase queryMessagesUseCase;
    private final ReplayDeadLetterUseCase replayDeadLetterUseCase;

    public MessageController(
            DispatchMessageUseCase dispatchMessageUseCase,
            DispatchBatchUseCase dispatchBatchUseCase,
            QueryMessagesUseCase queryMessagesUseCase,
            ReplayDeadLetterUseCase replayDeadLetterUseCase
    ) {
        this.dispatchMessageUseCase = dispatchMessageUseCase;
        this.dispatchBatchUseCase = dispatchBatchUseCase;
        this.queryMessagesUseCase = queryMessagesUseCase;
        this.replayDeadLetterUseCase = replayDeadLetterUseCase;
    }

    @PostMapping
    public ResponseEntity<MessageResponse> dispatch(
            @Valid @RequestBody CreateMessageRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            HttpServletRequest httpRequest
    ) {
        String correlationId = CorrelationIdFilter.resolve(httpRequest);
        DispatchResult result = dispatchMessageUseCase.dispatch(new DispatchMessageCommand(
                request.recipient(),
                request.subject(),
                request.body(),
                request.shouldSimulateFailure(),
                idempotencyKey,
                correlationId
        ));

        MessageResponse body = MessageResponse.fromDomain(result.message());
        if (result.deduplicated()) {
            return ResponseEntity.ok()
                    .header("X-Idempotency-Replayed", "true")
                    .body(body);
        }
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(body);
    }

    @PostMapping("/batch")
    public ResponseEntity<BatchDispatchResponse> dispatchBatch(
            @Valid @RequestBody CreateBatchRequest request,
            HttpServletRequest httpRequest
    ) {
        String correlationId = CorrelationIdFilter.resolve(httpRequest);
        List<Message> messages = dispatchBatchUseCase.dispatchBatch(new DispatchBatchCommand(
                request.recipient(),
                request.subject(),
                request.body(),
                request.count(),
                request.shouldSimulateFailure(),
                correlationId
        ));
        List<MessageResponse> items = messages.stream().map(MessageResponse::fromDomain).toList();
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(new BatchDispatchResponse(correlationId, items.size(), items));
    }

    @GetMapping
    public MessagePageResponse listMessages(
            @RequestParam(required = false) MessageStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return MessagePageResponse.fromDomain(queryMessagesUseCase.listMessages(status, page, size));
    }

    @GetMapping("/{id}")
    public MessageDetailResponse getMessage(@PathVariable UUID id) {
        return MessageDetailResponse.fromDomain(queryMessagesUseCase.getMessageDetail(id));
    }

    @PostMapping("/{id}/replay")
    public ResponseEntity<MessageResponse> replay(
            @PathVariable UUID id,
            HttpServletRequest httpRequest
    ) {
        String correlationId = CorrelationIdFilter.resolve(httpRequest);
        Message replayed = replayDeadLetterUseCase.replay(id, correlationId);
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(MessageResponse.fromDomain(replayed));
    }
}
