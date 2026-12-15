-- Motor Corporativo de Notificaciones (IN_APP + EMAIL, Outbox, Reglas, Plantillas, Auditoria de Entrega)

CREATE TABLE workflow_notification_rule (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    application_code VARCHAR(64) NOT NULL,
    process_definition_key VARCHAR(128) NULL,
    task_definition_key VARCHAR(128) NULL,
    event_type VARCHAR(50) NOT NULL,
    channel VARCHAR(20) NOT NULL,
    recipient_strategy VARCHAR(40) NOT NULL DEFAULT 'ASSIGNEE_OR_GROUP',
    template_code VARCHAR(80) NULL,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    due_soon_hours INT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_wf_notif_rule_lookup
    ON workflow_notification_rule (application_code, event_type, enabled);

CREATE TABLE workflow_notification_template (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    template_code VARCHAR(80) NOT NULL,
    application_code VARCHAR(64) NULL,
    channel VARCHAR(20) NOT NULL,
    subject_template VARCHAR(250) NOT NULL,
    body_template TEXT NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_wf_notif_tpl_code_app_ch UNIQUE (template_code, application_code, channel)
);

CREATE TABLE workflow_notification_outbox (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    dedup_key VARCHAR(220) NOT NULL,
    application_code VARCHAR(64) NOT NULL,
    process_instance_id VARCHAR(100) NULL,
    task_id VARCHAR(100) NULL,
    event_type VARCHAR(50) NOT NULL,
    channel VARCHAR(20) NOT NULL,
    recipient_user VARCHAR(120) NULL,
    recipient_role VARCHAR(80) NULL,
    recipient_email VARCHAR(200) NULL,
    cost_center_code VARCHAR(50) NULL,
    subject VARCHAR(250) NOT NULL,
    body TEXT NOT NULL,
    action_url VARCHAR(500) NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    retry_count INT NOT NULL DEFAULT 0,
    max_retries INT NOT NULL DEFAULT 3,
    next_retry_at TIMESTAMP NULL,
    last_error VARCHAR(1000) NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    processed_at TIMESTAMP NULL,
    CONSTRAINT uk_wf_notif_outbox_dedup UNIQUE (dedup_key)
);

CREATE INDEX idx_wf_notif_outbox_status_retry
    ON workflow_notification_outbox (status, next_retry_at);

CREATE TABLE workflow_notification_delivery_log (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    outbox_id BIGINT NOT NULL,
    application_code VARCHAR(64) NOT NULL,
    channel VARCHAR(20) NOT NULL,
    recipient VARCHAR(200) NULL,
    attempt_number INT NOT NULL,
    status VARCHAR(20) NOT NULL,
    provider_response VARCHAR(500) NULL,
    error_message VARCHAR(1000) NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_wf_notif_delivery_outbox
    ON workflow_notification_delivery_log (outbox_id);
