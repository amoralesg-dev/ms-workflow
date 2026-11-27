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
@Table(name = "workflow_app_registry")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WorkflowAppRegistry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "application_code", nullable = false, unique = true, length = 64)
    private String applicationCode;

    @Column(name = "application_name", nullable = false, length = 150)
    private String applicationName;

    @Column(name = "allowed_process_keys", nullable = false, length = 1000)
    private String allowedProcessKeys;

    @Column(name = "permission_prefix", nullable = false, length = 40)
    private String permissionPrefix;

    @Column(name = "service_client_id", length = 100)
    private String serviceClientId;

    @Column(name = "active", nullable = false)
    private Boolean active;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;
}
