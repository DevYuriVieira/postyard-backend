package com.postyard.worker.application.service;

import com.postyard.worker.application.port.in.PromoteDueRetriesUseCase;
import com.postyard.worker.application.port.out.JobStreamPort;

import java.time.Clock;
import java.util.Objects;

public final class RetryPromotionService implements PromoteDueRetriesUseCase {

    private final JobStreamPort jobStreamPort;
    private final Clock clock;

    public RetryPromotionService(JobStreamPort jobStreamPort, Clock clock) {
        this.jobStreamPort = Objects.requireNonNull(jobStreamPort);
        this.clock = Objects.requireNonNull(clock);
    }

    @Override
    public int promoteDueRetries(int batchSize) {
        return jobStreamPort.promoteDueRetries(clock.instant(), Math.max(1, batchSize));
    }
}
