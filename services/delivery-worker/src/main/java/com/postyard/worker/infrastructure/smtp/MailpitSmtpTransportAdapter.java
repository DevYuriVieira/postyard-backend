package com.postyard.worker.infrastructure.smtp;

import com.postyard.worker.application.port.out.EmailTransportPort;
import com.postyard.worker.domain.model.DispatchJob;
import com.postyard.worker.infrastructure.config.WorkerProperties;
import jakarta.mail.MessagingException;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;

@Component
public class MailpitSmtpTransportAdapter implements EmailTransportPort {

    private final JavaMailSender mailSender;
    private final String fromAddress;

    public MailpitSmtpTransportAdapter(JavaMailSender mailSender, WorkerProperties properties) {
        this.mailSender = mailSender;
        this.fromAddress = properties.fromAddress();
    }

    @Override
    public void send(DispatchJob job) {
        try {
            Session session = mailSender.createMimeMessage().getSession();
            // Override updateMessageID so Jakarta Mail preserves our deterministic idempotency header on send.
            MimeMessage mimeMessage = new MimeMessage(session) {
                @Override
                protected void updateMessageID() throws MessagingException {
                    setHeader("Message-ID", job.deterministicMessageId());
                }
            };
            MimeMessageHelper helper = new MimeMessageHelper(mimeMessage, false, StandardCharsets.UTF_8.name());
            helper.setFrom(fromAddress);
            helper.setTo(job.recipient());
            helper.setSubject(job.subject());
            helper.setText(job.body(), false);
            mimeMessage.setHeader("X-Correlation-ID", job.correlationId());
            mimeMessage.setHeader("X-Postyard-Message-ID", job.messageId().toString());
            mimeMessage.setHeader("X-Postyard-Attempt", String.valueOf(job.attemptNumber()));

            mailSender.send(mimeMessage);
        } catch (MessagingException | MailException ex) {
            throw new IllegalStateException("SMTP delivery failed: " + ex.getMessage(), ex);
        }
    }
}
