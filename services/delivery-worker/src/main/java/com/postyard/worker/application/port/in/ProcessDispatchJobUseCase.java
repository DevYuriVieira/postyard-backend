package com.postyard.worker.application.port.in;

import com.postyard.worker.domain.model.ClaimedJobRecord;

public interface ProcessDispatchJobUseCase {

    void process(ClaimedJobRecord record);
}
