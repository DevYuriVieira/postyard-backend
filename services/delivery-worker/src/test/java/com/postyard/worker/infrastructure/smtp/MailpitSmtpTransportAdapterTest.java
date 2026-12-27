package com.postyard.worker.infrastructure.smtp;

import com.postyard.worker.domain.model.DispatchJob;
import com.postyard.worker.infrastructure.config.WorkerProperties;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;

import java.time.Instant;
import java.util.Properties;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MailpitSmtpTransportAdapterTest {

    @Mock
    private JavaMailSender mailSender;

    private MailpitSmtpTransportAdapter adapter;

    @BeforeEach
    void setUp() {
        WorkerProperties properties = new WorkerProperties(
                "noreply@postyard.local", 3, 30000L, 1000L, 10, 5000L, 1000L, 50,
                3000L, 10L, 300L, 15000L, 1000L, 30000L, 10000L, 5000L,
                new WorkerProperties.Streams("jobs", "outcomes", "dlq"),
                new WorkerProperties.Queues("retry"),
                new WorkerProperties.Groups("workers"),
                "dedupe:", "worker:"
        );
        adapter = new MailpitSmtpTransportAdapter(mailSender, properties);
        when(mailSender.createMimeMessage()).thenReturn(new MimeMessage(Session.getInstance(new Properties())));
    }

    @Test
    void shouldPreserveDeterministicMessageIdAndTraceHeadersOnSend() throws Exception {
        UUID id = UUID.fromString("11111111-2222-3333-4444-555555555555");
        DispatchJob job = new DispatchJob(
                id, "corr-smtp-1", "receiver@postyard.local", "Alert", "Body text", false, 2, 3, Instant.now()
        );

        adapter.send(job);

        ArgumentCaptor<MimeMessage> captor = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mailSender).send(captor.capture());
        MimeMessage sent = captor.getValue();
        sent.saveChanges();

        assertThat(sent.getMessageID()).isEqualTo(job.deterministicMessageId());
        assertThat(sent.getHeader("X-Correlation-ID", null)).isEqualTo("corr-smtp-1");
        assertThat(sent.getHeader("X-Postyard-Message-ID", null)).isEqualTo(id.toString());
        assertThat(sent.getHeader("X-Postyard-Attempt", null)).isEqualTo("2");
        assertThat(sent.getSubject()).isEqualTo("Alert");
    }

    @Test
    void shouldWrapMailExceptionIntoIllegalStateException() {
        DispatchJob job = new DispatchJob(
                UUID.randomUUID(), "corr-err", "receiver@postyard.local", "Fail", "Body", false, 1, 3, Instant.now()
        );
        doThrow(new MailSendException("Connection refused")).when(mailSender).send(any(MimeMessage.class));

        assertThatThrownBy(() -> adapter.send(job))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("SMTP delivery failed");
    }
}
