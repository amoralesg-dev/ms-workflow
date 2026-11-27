package com.rassini.workflow.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Entity
@Table(name = "workflow_instance_link")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WorkflowInstanceLink {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "application_code", nullable = false, length = 64)
    private String applicationCode;

    @Column(name = "process_definition_key", nullable = false, length = 120)
    private String processDefinitionKey;

    @Column(name = "process_definition_version", nullable = false)
    private Integer processDefinitionVersion;

    @Column(name = "business_key", nullable = false, length = 150)
    private String businessKey;

    @Column(name = "business_entity_type", nullable = false, length = 80)
    private String businessEntityType;

    @Column(name = "business_entity_id", nullable = false, length = 80)
    private String businessEntityId;

    @Column(name = "process_instance_id", nullable = false, unique = true, length = 100)
    private String processInstanceId;

    @Column(name = "idempotency_key", nullable = false, unique = true, length = 150)
    private String idempotencyKey;

    @Column(name = "requested_by", nullable = false, length = 120)
    private String requestedBy;

    @Column(name = "cost_center_code", length = 50)
    private String costCenterCode;

    @Column(name = "status", nullable = false, length = 40)
    private String status;

    @Column(name = "current_activity_id", length = 120)
    private String currentActivityId;

    @Column(name = "current_activity_name", length = 200)
    private String currentActivityName;

    @Column(name = "variables_json", columnDefinition = "TEXT")
    private String variablesJson;

    @Version
    @Column(name = "version_lock", nullable = false)
    private Long versionLock;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "completed_at")
    private LocalDateTime completedAt;
}
