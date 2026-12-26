package com.postyard.dispatch.domain.exception;

import com.postyard.dispatch.domain.model.MessageStatus;

import java.util.UUID;

public final class InvalidReplayStateException extends RuntimeException {

    private final UUID messageId;
    private final MessageStatus currentStatus;

    public InvalidReplayStateException(UUID messageId, MessageStatus currentStatus) {
        super("Message " + messageId + " cannot be replayed from status " + currentStatus);
        this.messageId = messageId;
        this.currentStatus = currentStatus;
    }

    public UUID getMessageId() {
        return messageId;
    }

    public MessageStatus getCurrentStatus() {
        return currentStatus;
    }
}
