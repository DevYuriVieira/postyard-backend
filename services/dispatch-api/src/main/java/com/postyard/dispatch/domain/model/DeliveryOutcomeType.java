package com.postyard.dispatch.domain.model;

public enum DeliveryOutcomeType {
    PROCESSING,
    SENT,
    RETRY_SCHEDULED,
    DEAD_LETTER
}
