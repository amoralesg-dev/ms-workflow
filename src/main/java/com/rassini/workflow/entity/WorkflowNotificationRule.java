package com.rassini.workflow.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "workflow_notification_rule")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class WorkflowNotificationRule {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "application_code", nullable = false, length = 64)
    private String applicationCode;

    @Column(name = "process_definition_key", length = 128)
    private String processDefinitionKey;

    @Column(name = "task_definition_key", length = 128)
    private String taskDefinitionKey;

    @Column(name = "event_type", nullable = false, length = 50)
    private String eventType;

    /** Canales permitidos: IN_APP, EMAIL */
    @Column(name = "channel", nullable = false, length = 20)
    private String channel;

    @Column(name = "recipient_strategy", nullable = false, length = 40)
    @Builder.Default
    private String recipientStrategy = "ASSIGNEE_OR_GROUP";

    @Column(name = "template_code", length = 80)
    private String templateCode;

    @Column(name = "enabled", nullable = false)
    @Builder.Default
    private boolean enabled = true;

    @Column(name = "due_soon_hours")
    private Integer dueSoonHours;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}
