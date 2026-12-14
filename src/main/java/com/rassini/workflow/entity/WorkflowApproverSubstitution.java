package com.rassini.workflow.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "workflow_approver_substitution")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class WorkflowApproverSubstitution {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "titular_username", nullable = false, length = 100)
    private String titularUsername;

    @Column(name = "substitute_username", nullable = false, length = 100)
    private String substituteUsername;

    @Column(name = "application_code", length = 64)
    private String applicationCode;

    @Column(name = "process_definition_key", length = 128)
    private String processDefinitionKey;

    @Column(name = "reason", nullable = false, length = 500)
    private String reason;

    @Column(name = "include_pending_tasks", nullable = false)
    private boolean includePendingTasks;

    @Column(name = "status", nullable = false, length = 20)
    private String status;

    @Column(name = "starts_at", nullable = false)
    private LocalDateTime startsAt;

    @Column(name = "ends_at", nullable = false)
    private LocalDateTime endsAt;

    @Column(name = "cancelled_by", length = 100)
    private String cancelledBy;

    @Column(name = "cancelled_at")
    private LocalDateTime cancelledAt;

    @Column(name = "cancellation_reason", length = 500)
    private String cancellationReason;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}
