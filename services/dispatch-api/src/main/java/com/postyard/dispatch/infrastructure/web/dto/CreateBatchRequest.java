package com.postyard.dispatch.infrastructure.web.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateBatchRequest(
        @NotBlank(message = "recipient is required")
        @Email(message = "recipient must be a valid email address")
        @Size(max = 245, message = "recipient must not exceed 245 characters")
        String recipient,

        @NotBlank(message = "subject is required")
        @Size(max = 180, message = "subject must not exceed 180 characters")
        String subject,

        @NotBlank(message = "body is required")
        @Size(max = 10000, message = "body must not exceed 10000 characters")
        String body,

        @Min(value = 1, message = "count must be at least 1")
        @Max(value = 100, message = "count must not exceed 100")
        int count,

        Boolean simulateFailure
) {
    public boolean shouldSimulateFailure() {
        return Boolean.TRUE.equals(simulateFailure);
    }
}
