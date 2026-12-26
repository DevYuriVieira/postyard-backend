package com.postyard.dispatch.domain.exception;

import java.util.UUID;

public final class MessageNotFoundException extends RuntimeException {

    private final UUID messageId;

    public MessageNotFoundException(UUID messageId) {
        super("Message not found: " + messageId);
        this.messageId = messageId;
    }

    public UUID getMessageId() {
        return messageId;
    }
}
