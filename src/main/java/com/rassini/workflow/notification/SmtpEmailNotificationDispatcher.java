package com.rassini.workflow.notification;

import com.rassini.workflow.entity.WorkflowNotificationOutbox;
import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;

/**
 * Adaptador EMAIL SMTP corporativo (reutiliza los parámetros autorizados de Office365/STARTTLS
 * usados en Graphite, sin acoplamiento funcional ni dependencia hacia Graphite).
 * Soporta redirección temporal de destinatarios (override-to) y prefijo de asunto para pruebas LOCAL.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.workflow.notifications.email.transport", havingValue = "smtp")
public class SmtpEmailNotificationDispatcher implements NotificationChannelDispatcher {

    private final JavaMailSender mailSender;

    @Value("${spring.mail.username:botrss@rassini.com}")
    private String fromAddress;

    @Value("${app.workflow.notifications.email.override-to:}")
    private String overrideTo;

    @Value("${app.workflow.notifications.email.subject-prefix:}")
    private String subjectPrefix;

    @Override
    public NotificationChannel channel() {
        return NotificationChannel.EMAIL;
    }

    @Override
    public String dispatch(WorkflowNotificationOutbox outbox) {
        String originalRecipient = outbox.getRecipientEmail() != null && !outbox.getRecipientEmail().isBlank()
                ? outbox.getRecipientEmail().trim()
                : (outbox.getRecipientUser() != null ? outbox.getRecipientUser().trim() : "N/A");

        String effectiveTo = (overrideTo != null && !overrideTo.isBlank())
                ? overrideTo.trim()
                : originalRecipient;

        if (effectiveTo == null || effectiveTo.isBlank() || !effectiveTo.contains("@")) {
            throw new IllegalStateException("Destinatario de correo inválido para outboxId=" + outbox.getId());
        }

        String subject = outbox.getSubject() != null ? outbox.getSubject() : "Notificación de Workflow";
        if (subjectPrefix != null && !subjectPrefix.isBlank() && !subject.startsWith(subjectPrefix)) {
            subject = subjectPrefix.trim() + " " + subject;
        }

        try {
            MimeMessage mime = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(mime, true, StandardCharsets.UTF_8.name());
            helper.setFrom(fromAddress);
            helper.setTo(effectiveTo);
            mime.setSubject(subject, StandardCharsets.UTF_8.name());
            String rawBody = outbox.getBody() != null ? outbox.getBody() : "";
            boolean isHtml = rawBody.trim().startsWith("<");
            if (isHtml) {
                String plainAlt = rawBody.replaceAll("<[^>]+>", " ").replaceAll("\\s+", " ").trim();
                helper.setText(plainAlt, rawBody);
            } else {
                helper.setText(rawBody, false);
            }

            mailSender.send(mime);

            String auditResp = "SMTP_SENT:from=" + fromAddress
                    + ";originalTo=" + originalRecipient
                    + ";effectiveTo=" + effectiveTo
                    + ";app=" + outbox.getApplicationCode()
                    + ";event=" + outbox.getEventType()
                    + ";taskId=" + outbox.getTaskId();
            log.info("[NOTIF-EMAIL-SMTP] {}", auditResp);
            return auditResp;
        } catch (Exception ex) {
            throw new IllegalStateException("Error enviando correo SMTP: " + ex.getMessage(), ex);
        }
    }
}
