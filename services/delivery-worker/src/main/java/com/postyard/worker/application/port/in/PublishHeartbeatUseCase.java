package com.postyard.worker.application.port.in;

public interface PublishHeartbeatUseCase {

    void publishHeartbeat();

    void deregister();
}
