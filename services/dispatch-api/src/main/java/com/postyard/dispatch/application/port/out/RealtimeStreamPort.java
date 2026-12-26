package com.postyard.dispatch.application.port.out;

import com.postyard.dispatch.domain.model.RealtimeEvent;

public interface RealtimeStreamPort {

    void broadcast(RealtimeEvent event);
}
