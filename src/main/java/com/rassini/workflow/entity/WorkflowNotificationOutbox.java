package com.rassini.workflow.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "workflow_notification_outbox")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class WorkflowNotificationOutbox {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "dedup_key", nullable = false, unique = true, length = 220)
    private String dedupKey;

    @Column(name = "application_code", nullable = false, length = 64)
    private String applicationCode;

    @Column(name = "process_instance_id", length = 100)
    private String processInstanceId;

    @Column(name = "task_id", length = 100)
    private String taskId;

    @Column(name = "event_type", nullable = false, length = 50)
    private String eventType;

    @Column(name = "channel", nullable = false, length = 20)
    private String channel;

    @Column(name = "recipient_user", length = 120)
    private String recipientUser;

    @Column(name = "recipient_role", length = 80)
    private String recipientRole;

    @Column(name = "recipient_email", length = 200)
    private String recipientEmail;

    @Column(name = "cost_center_code", length = 50)
    private String costCenterCode;

    @Column(name = "subject", nullable = false, length = 250)
    private String subject;

    @Column(name = "body", nullable = false, columnDefinition = "TEXT")
    private String body;

    @Column(name = "action_url", length = 500)
    private String actionUrl;

    /** PENDING, SENT, RETRY, FAILED */
    @Column(name = "status", nullable = false, length = 20)
    @Builder.Default
    private String status = "PENDING";

    @Column(name = "retry_count", nullable = false)
    @Builder.Default
    private int retryCount = 0;

    @Column(name = "max_retries", nullable = false)
    @Builder.Default
    private int maxRetries = 3;

    @Column(name = "next_retry_at")
    private LocalDateTime nextRetryAt;

    @Column(name = "last_error", length = 1000)
    private String lastError;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "processed_at")
    private LocalDateTime processedAt;
}
