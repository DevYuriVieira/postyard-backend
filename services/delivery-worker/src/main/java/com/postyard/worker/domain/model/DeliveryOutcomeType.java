package com.postyard.worker.domain.model;

public enum DeliveryOutcomeType {
    PROCESSING,
    SENT,
    RETRY_SCHEDULED,
    DEAD_LETTER
}
