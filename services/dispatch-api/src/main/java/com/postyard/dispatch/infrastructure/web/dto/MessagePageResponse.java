package com.postyard.dispatch.infrastructure.web.dto;

import com.postyard.dispatch.application.port.in.QueryMessagesUseCase.MessagePage;

import java.util.List;

public record MessagePageResponse(
        List<MessageResponse> items,
        int page,
        int size,
        long totalElements,
        int totalPages
) {
    public static MessagePageResponse fromDomain(MessagePage messagePage) {
        return new MessagePageResponse(
                messagePage.items().stream().map(MessageResponse::fromDomain).toList(),
                messagePage.page(),
                messagePage.size(),
                messagePage.totalElements(),
                messagePage.totalPages()
        );
    }
}
