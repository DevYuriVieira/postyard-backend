package com.postyard.dispatch.infrastructure.web.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateMessageRequest(
        @NotBlank(message = "recipient is required")
        @Email(message = "recipient must be a valid email address")
        @Size(max = 255, message = "recipient must not exceed 255 characters")
        String recipient,

        @NotBlank(message = "subject is required")
        @Size(max = 200, message = "subject must not exceed 200 characters")
        String subject,

        @NotBlank(message = "body is required")
        @Size(max = 10000, message = "body must not exceed 10000 characters")
        String body,

        Boolean simulateFailure
) {
    public boolean shouldSimulateFailure() {
        return Boolean.TRUE.equals(simulateFailure);
    }
}
