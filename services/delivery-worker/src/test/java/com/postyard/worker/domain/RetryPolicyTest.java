package com.postyard.worker.domain;

import com.postyard.worker.domain.model.DispatchJob;
import com.postyard.worker.domain.model.RetryPolicy;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class RetryPolicyTest {

    @Test
    void shouldComputeBoundedFullJitterExponentialBackoff() {
        RetryPolicy maxFactor = new RetryPolicy(1_000L, 10_000L, () -> 1.0);
        RetryPolicy halfFactor = new RetryPolicy(1_000L, 10_000L, () -> 0.5);
        RetryPolicy minFactor = new RetryPolicy(1_000L, 10_000L, () -> 0.0);

        assertThat(maxFactor.computeDelay(1)).isEqualTo(Duration.ofMillis(1_000));
        assertThat(maxFactor.computeDelay(2)).isEqualTo(Duration.ofMillis(2_000));
        assertThat(maxFactor.computeDelay(3)).isEqualTo(Duration.ofMillis(4_000));
        assertThat(maxFactor.computeDelay(5)).isEqualTo(Duration.ofMillis(10_000));

        assertThat(halfFactor.computeDelay(3)).isEqualTo(Duration.ofMillis(2_000));
        assertThat(minFactor.computeDelay(3)).isEqualTo(Duration.ofMillis(1));
    }

    @Test
    void shouldEvaluateRetryEligibilityAndDeterministicMessageId() {
        RetryPolicy policy = new RetryPolicy(1_000L, 30_000L);
        assertThat(policy.canRetry(1, 3)).isTrue();
        assertThat(policy.canRetry(2, 3)).isTrue();
        assertThat(policy.canRetry(3, 3)).isFalse();

        UUID id = UUID.fromString("11111111-2222-3333-4444-555555555555");
        DispatchJob job = new DispatchJob(
                id, "corr-1", "a@b.com", "Subj", "Body", false, 1, 3, Instant.parse("2026-12-26T12:00:00Z")
        );

        assertThat(job.deterministicMessageId())
                .isEqualTo("<postyard-11111111-2222-3333-4444-555555555555-attempt-1@postyard.local>");
        assertThat(job.nextAttempt().attemptNumber()).isEqualTo(2);
    }
}
