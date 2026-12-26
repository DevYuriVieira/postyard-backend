package com.postyard.worker.application.port.in;

public interface ReclaimOrphanJobsUseCase {

    int reclaimAndProcess(int batchSize);
}
