package com.postyard.dispatch.infrastructure.web;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api/events")
public class SseEventController {

    private final SseEmitterHub sseEmitterHub;

    public SseEventController(SseEmitterHub sseEmitterHub) {
        this.sseEmitterHub = sseEmitterHub;
    }

    @GetMapping(produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamEvents() {
        return sseEmitterHub.subscribe();
    }
}
