package com.postyard.dispatch.infrastructure.web.dto;

import com.postyard.dispatch.application.port.in.QueryMessagesUseCase.MessageDetail;

import java.util.List;

public record MessageDetailResponse(
        MessageResponse message,
        List<DeliveryAttemptResponse> attempts
) {
    public static MessageDetailResponse fromDomain(MessageDetail detail) {
        return new MessageDetailResponse(
                MessageResponse.fromDomain(detail.message()),
                detail.attempts().stream().map(DeliveryAttemptResponse::fromDomain).toList()
        );
    }
}
