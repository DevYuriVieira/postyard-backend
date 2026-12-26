package com.postyard.worker.application.port.out;

import com.postyard.worker.domain.model.DispatchJob;

public interface EmailTransportPort {

    void send(DispatchJob job);
}
