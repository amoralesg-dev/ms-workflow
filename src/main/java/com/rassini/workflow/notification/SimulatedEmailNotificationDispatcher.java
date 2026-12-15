package com.rassini.workflow.notification;

import com.rassini.workflow.entity.WorkflowNotificationOutbox;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Adaptador EMAIL simulado para pruebas automatizadas y ejecuciones sin SMTP habilitado.
 * No envía correos reales.
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "app.workflow.notifications.email.transport", havingValue = "simulated", matchIfMissing = true)
public class SimulatedEmailNotificationDispatcher implements NotificationChannelDispatcher {

    private final List<WorkflowNotificationOutbox> sentEmails = new CopyOnWriteArrayList<>();

    @Override
    public NotificationChannel channel() {
        return NotificationChannel.EMAIL;
    }

    @Override
    public String dispatch(WorkflowNotificationOutbox outbox) {
        String recipient = outbox.getRecipientEmail() != null && !outbox.getRecipientEmail().isBlank()
                ? outbox.getRecipientEmail()
                : (outbox.getRecipientUser() != null ? outbox.getRecipientUser() + "@rassini.local" : null);
        if (recipient == null || recipient.isBlank()) {
            throw new IllegalStateException("No se pudo resolver correo destinatario para outboxId=" + outbox.getId());
        }
        sentEmails.add(outbox);
        log.info("[NOTIF-EMAIL-SIMULATED] app={} event={} to={} subject='{}' url={}",
                outbox.getApplicationCode(), outbox.getEventType(), recipient, outbox.getSubject(), outbox.getActionUrl());
        return "SIMULATED_EMAIL_OK:to=" + recipient;
    }

    public List<WorkflowNotificationOutbox> getSentEmails() {
        return List.copyOf(sentEmails);
    }

    public void clearSentEmails() {
        sentEmails.clear();
    }
}
