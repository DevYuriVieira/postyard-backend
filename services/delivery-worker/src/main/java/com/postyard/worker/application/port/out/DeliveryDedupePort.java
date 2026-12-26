package com.postyard.worker.application.port.out;

import java.util.UUID;

public interface DeliveryDedupePort {

    boolean tryAcquire(UUID messageId, int attemptNumber);
}
