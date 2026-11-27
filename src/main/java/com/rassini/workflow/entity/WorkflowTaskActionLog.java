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
@Table(name = "workflow_task_action_log")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WorkflowTaskActionLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "process_instance_id", nullable = false, length = 100)
    private String processInstanceId;

    @Column(name = "task_id", nullable = false, length = 100)
    private String taskId;

    @Column(name = "task_definition_key", nullable = false, length = 120)
    private String taskDefinitionKey;

    @Column(name = "task_name", nullable = false, length = 200)
    private String taskName;

    @Column(name = "action_type", nullable = false, length = 50)
    private String actionType;

    @Column(name = "performed_by", nullable = false, length = 120)
    private String performedBy;

    @Column(name = "performed_role", length = 120)
    private String performedRole;

    @Column(name = "comment", length = 1000)
    private String comment;

    @Column(name = "idempotency_key", nullable = false, unique = true, length = 150)
    private String idempotencyKey;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;
}
