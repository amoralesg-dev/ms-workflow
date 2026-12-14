package com.rassini.workflow.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Entity
@Table(name = "workflow_notification")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WorkflowNotification {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "application_code", nullable = false, length = 64)
    private String applicationCode;

    @Column(name = "process_instance_id", nullable = false, length = 100)
    private String processInstanceId;

    @Column(name = "task_id", length = 100)
    private String taskId;

    @Column(name = "recipient_user", length = 120)
    private String recipientUser;

    @Column(name = "recipient_role", length = 80)
    private String recipientRole;

    @Column(name = "cost_center_code", length = 50)
    private String costCenterCode;

    @Column(name = "title", nullable = false, length = 200)
    private String title;

    @Column(name = "message", nullable = false, length = 1000)
    private String message;

    @Column(name = "read_flag", nullable = false)
    private Boolean readFlag;

    @Column(name = "event_type", nullable = false, length = 40)
    private String eventType;

    @Column(name = "dedup_key", unique = true, length = 200)
    private String dedupKey;

    @Column(name = "read_at")
    private LocalDateTime readAt;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;
}
