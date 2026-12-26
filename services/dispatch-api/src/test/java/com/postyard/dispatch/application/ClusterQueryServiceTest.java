package com.postyard.dispatch.application;

import com.postyard.dispatch.application.port.in.QueryClusterStateUseCase.ClusterState;
import com.postyard.dispatch.application.port.out.MessageRepositoryPort;
import com.postyard.dispatch.application.port.out.WorkerRegistryPort;
import com.postyard.dispatch.application.port.out.WorkerRegistryPort.StreamQueueStats;
import com.postyard.dispatch.application.service.ClusterQueryService;
import com.postyard.dispatch.domain.model.MessageStatus;
import com.postyard.dispatch.domain.model.WorkerHeartbeat;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ClusterQueryServiceTest {

    @Mock
    private MessageRepositoryPort messageRepository;
    @Mock
    private WorkerRegistryPort workerRegistry;

    @Test
    void shouldAggregateDatabaseStatusCountsAndRedisStreamMetrics() {
        Instant now = Instant.parse("2026-12-26T16:40:00Z");
        when(messageRepository.countByStatus()).thenReturn(Map.of(
                MessageStatus.QUEUED, 4L,
                MessageStatus.SENT, 25L,
                MessageStatus.DEAD_LETTER, 1L
        ));
        when(workerRegistry.readStreamStats()).thenReturn(new StreamQueueStats(12L, 3L, 1L));
        when(workerRegistry.listActiveWorkers()).thenReturn(List.of(
                new WorkerHeartbeat("worker-1", now.minusSeconds(60), now, 15L),
                new WorkerHeartbeat("worker-2", now.minusSeconds(60), now, 10L)
        ));

        ClusterQueryService service = new ClusterQueryService(messageRepository, workerRegistry);
        ClusterState state = service.getClusterState();

        assertThat(state.workers()).hasSize(2);
        assertThat(state.metrics().queuedCount()).isEqualTo(4L);
        assertThat(state.metrics().processingCount()).isZero();
        assertThat(state.metrics().retryScheduledCount()).isZero();
        assertThat(state.metrics().sentCount()).isEqualTo(25L);
        assertThat(state.metrics().deadLetterCount()).isEqualTo(1L);
        assertThat(state.metrics().jobsStreamLength()).isEqualTo(12L);
        assertThat(state.metrics().retryQueueSize()).isEqualTo(3L);
        assertThat(state.metrics().dlqStreamLength()).isEqualTo(1L);
    }
}
