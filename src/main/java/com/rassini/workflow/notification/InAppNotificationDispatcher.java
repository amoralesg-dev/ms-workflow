package com.rassini.workflow.notification;

import com.rassini.workflow.entity.WorkflowNotification;
import com.rassini.workflow.entity.WorkflowNotificationOutbox;
import com.rassini.workflow.repository.WorkflowNotificationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * Adaptador de canal IN_APP que reutiliza directamente la tabla existente workflow_notification
 * y su mecanismo de deduplicación por dedup_key.
 */
@Component
@RequiredArgsConstructor
public class InAppNotificationDispatcher implements NotificationChannelDispatcher {

    private final WorkflowNotificationRepository notificationRepository;

    @Override
    public NotificationChannel channel() {
        return NotificationChannel.IN_APP;
    }

    @Override
    public String dispatch(WorkflowNotificationOutbox outbox) {
        if (notificationRepository.existsByDedupKey(outbox.getDedupKey())) {
            return "IN_APP_ALREADY_EXISTS";
        }
        String message = outbox.getBody();
        if (outbox.getActionUrl() != null && !outbox.getActionUrl().isBlank() && !message.contains(outbox.getActionUrl())) {
            message = message + " | " + outbox.getActionUrl();
        }
        if (message.length() > 1000) {
            message = message.substring(0, 997) + "...";
        }
        String title = outbox.getSubject().length() > 200
                ? outbox.getSubject().substring(0, 197) + "..."
                : outbox.getSubject();

        WorkflowNotification saved = notificationRepository.save(WorkflowNotification.builder()
                .applicationCode(outbox.getApplicationCode())
                .processInstanceId(outbox.getProcessInstanceId() != null ? outbox.getProcessInstanceId() : "N/A")
                .taskId(outbox.getTaskId())
                .recipientUser(outbox.getRecipientUser())
                .recipientRole(outbox.getRecipientRole())
                .costCenterCode(outbox.getCostCenterCode())
                .eventType(outbox.getEventType())
                .dedupKey(outbox.getDedupKey())
                .title(title)
                .message(message)
                .readFlag(false)
                .createdAt(LocalDateTime.now())
                .build());
        return "IN_APP_SAVED:id=" + saved.getId();
    }
}
