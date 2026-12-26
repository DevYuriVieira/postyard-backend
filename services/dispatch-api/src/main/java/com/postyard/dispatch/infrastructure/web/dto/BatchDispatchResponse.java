package com.postyard.dispatch.infrastructure.web.dto;

import java.util.List;

public record BatchDispatchResponse(
        String correlationId,
        int count,
        List<MessageResponse> items
) {
}
