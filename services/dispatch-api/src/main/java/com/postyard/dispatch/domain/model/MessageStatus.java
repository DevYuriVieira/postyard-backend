package com.postyard.dispatch.domain.model;

public enum MessageStatus {
    QUEUED,
    PROCESSING,
    RETRY_SCHEDULED,
    SENT,
    DEAD_LETTER;

    public boolean isTerminal() {
        return this == SENT;
    }
}
