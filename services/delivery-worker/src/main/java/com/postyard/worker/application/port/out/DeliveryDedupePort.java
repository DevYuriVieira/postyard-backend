package com.postyard.worker.application.port.out;

import java.util.UUID;

public interface DeliveryDedupePort {

    boolean isAlreadySent(UUID messageId, int attemptNumber);

    void markSent(UUID messageId, int attemptNumber);
}
