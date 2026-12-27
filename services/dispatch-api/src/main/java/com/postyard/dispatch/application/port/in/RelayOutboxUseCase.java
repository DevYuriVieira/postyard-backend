package com.postyard.dispatch.application.port.in;

import java.time.Duration;

public interface RelayOutboxUseCase {

    int relayPending(int batchSize);

    int purgePublishedOlderThan(Duration retention);
}
