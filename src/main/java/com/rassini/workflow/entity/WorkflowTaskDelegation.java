package com.rassini.workflow.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "workflow_task_delegation")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class WorkflowTaskDelegation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "task_id", nullable = false, length = 64)
    private String taskId;

    @Column(name = "process_instance_id", nullable = false, length = 64)
    private String processInstanceId;

    @Column(name = "process_definition_key", nullable = false, length = 128)
    private String processDefinitionKey;

    @Column(name = "application_code", nullable = false, length = 64)
    private String applicationCode;

    @Column(name = "delegation_type", nullable = false, length = 20)
    private String delegationType;

    @Column(name = "original_owner", length = 100)
    private String originalOwner;

    @Column(name = "delegated_to", nullable = false, length = 100)
    private String delegatedTo;

    @Column(name = "authorized_by", nullable = false, length = 100)
    private String authorizedBy;

    @Column(name = "reason", nullable = false, length = 500)
    private String reason;

    @Column(name = "status", nullable = false, length = 20)
    private String status;

    @Column(name = "starts_at", nullable = false)
    private LocalDateTime startsAt;

    @Column(name = "expires_at")
    private LocalDateTime expiresAt;

    @Column(name = "revoked_by", length = 100)
    private String revokedBy;

    @Column(name = "revoked_at")
    private LocalDateTime revokedAt;

    @Column(name = "revocation_reason", length = 500)
    private String revocationReason;

    @Column(name = "substitution_id")
    private Long substitutionId;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;
}
