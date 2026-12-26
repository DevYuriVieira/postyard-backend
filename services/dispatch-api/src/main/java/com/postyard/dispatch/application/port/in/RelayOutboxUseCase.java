package com.postyard.dispatch.application.port.in;

public interface RelayOutboxUseCase {

    int relayPending(int batchSize);
}
