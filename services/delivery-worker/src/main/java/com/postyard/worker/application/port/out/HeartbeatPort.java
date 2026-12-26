package com.postyard.worker.application.port.out;

import java.time.Instant;

public interface HeartbeatPort {

    void publish(String hostname, Instant startedAt, Instant lastBeatAt, long processedCount);

    void remove(String hostname);
}
