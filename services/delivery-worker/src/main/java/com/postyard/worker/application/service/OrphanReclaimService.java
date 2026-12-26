package com.postyard.worker.application.service;

import com.postyard.worker.application.port.in.ProcessDispatchJobUseCase;
import com.postyard.worker.application.port.in.ReclaimOrphanJobsUseCase;
import com.postyard.worker.application.port.out.JobStreamPort;
import com.postyard.worker.domain.model.ClaimedJobRecord;

import java.time.Duration;
import java.util.List;
import java.util.Objects;

public final class OrphanReclaimService implements ReclaimOrphanJobsUseCase {

    private final JobStreamPort jobStreamPort;
    private final ProcessDispatchJobUseCase processDispatchJobUseCase;
    private final Duration claimIdleDuration;

    public OrphanReclaimService(
            JobStreamPort jobStreamPort,
            ProcessDispatchJobUseCase processDispatchJobUseCase,
            Duration claimIdleDuration
    ) {
        this.jobStreamPort = Objects.requireNonNull(jobStreamPort);
        this.processDispatchJobUseCase = Objects.requireNonNull(processDispatchJobUseCase);
        this.claimIdleDuration = Objects.requireNonNull(claimIdleDuration);
    }

    @Override
    public int reclaimAndProcess(int batchSize) {
        List<ClaimedJobRecord> orphans = jobStreamPort.reclaimOrphanJobs(claimIdleDuration, Math.max(1, batchSize));
        for (ClaimedJobRecord record : orphans) {
            processDispatchJobUseCase.process(record);
        }
        return orphans.size();
    }
}
