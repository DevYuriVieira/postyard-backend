package com.postyard.worker.domain.model;

import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.DoubleSupplier;

public final class RetryPolicy {

    private final long baseDelayMs;
    private final long maxDelayMs;
    private final DoubleSupplier randomUnit;

    public RetryPolicy(long baseDelayMs, long maxDelayMs) {
        this(baseDelayMs, maxDelayMs, () -> ThreadLocalRandom.current().nextDouble());
    }

    public RetryPolicy(long baseDelayMs, long maxDelayMs, DoubleSupplier randomUnit) {
        if (baseDelayMs < 1) {
            throw new IllegalArgumentException("baseDelayMs must be >= 1");
        }
        if (maxDelayMs < baseDelayMs) {
            throw new IllegalArgumentException("maxDelayMs must be >= baseDelayMs");
        }
        this.baseDelayMs = baseDelayMs;
        this.maxDelayMs = maxDelayMs;
        this.randomUnit = Objects.requireNonNull(randomUnit, "randomUnit must not be null");
    }

    public boolean canRetry(int attemptNumber, int maxAttempts) {
        return attemptNumber < maxAttempts;
    }

    // Full-Jitter backoff random(0, min(cap, base * 2^(attempt - 1))) prevents synchronized retry storms.
    public Duration computeDelay(int attemptNumber) {
        if (attemptNumber < 1) {
            throw new IllegalArgumentException("attemptNumber must be >= 1");
        }
        int exponent = Math.min(20, attemptNumber - 1);
        long multiplier = 1L << exponent;
        long exponential = baseDelayMs > Long.MAX_VALUE / multiplier ? maxDelayMs : baseDelayMs * multiplier;
        long ceiling = Math.min(maxDelayMs, exponential);
        double factor = Math.max(0.0, Math.min(1.0, randomUnit.getAsDouble()));
        long delayMs = Math.max(1L, Math.round(factor * ceiling));
        return Duration.ofMillis(delayMs);
    }
}
