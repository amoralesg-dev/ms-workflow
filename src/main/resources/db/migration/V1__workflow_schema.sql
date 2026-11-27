-- =================================================================================
-- V1__workflow_schema.sql
-- Esquema corporativo de administración y correlación de workflows (ms-workflow)
-- Independiente de cualquier entidad de negocio (Requisición, Cotización, Factura)
-- =================================================================================

CREATE TABLE IF NOT EXISTS workflow_app_registry (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    application_code VARCHAR(64) NOT NULL UNIQUE,
    application_name VARCHAR(150) NOT NULL,
    allowed_process_keys VARCHAR(1000) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS workflow_instance_link (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    application_code VARCHAR(64) NOT NULL,
    process_definition_key VARCHAR(120) NOT NULL,
    process_definition_version INTEGER NOT NULL,
    business_key VARCHAR(150) NOT NULL,
    business_entity_type VARCHAR(80) NOT NULL,
    business_entity_id VARCHAR(80) NOT NULL,
    process_instance_id VARCHAR(100) NOT NULL UNIQUE,
    idempotency_key VARCHAR(150) NOT NULL UNIQUE,
    requested_by VARCHAR(120) NOT NULL,
    cost_center_code VARCHAR(50),
    status VARCHAR(40) NOT NULL,
    current_activity_id VARCHAR(120),
    current_activity_name VARCHAR(200),
    variables_json TEXT,
    version_lock BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    completed_at TIMESTAMP NULL
);

CREATE INDEX idx_wf_app_entity ON workflow_instance_link (application_code, business_entity_type, business_entity_id);
CREATE INDEX idx_wf_status ON workflow_instance_link (status);
CREATE INDEX idx_wf_process_key ON workflow_instance_link (process_definition_key);

CREATE TABLE IF NOT EXISTS workflow_task_action_log (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    process_instance_id VARCHAR(100) NOT NULL,
    task_id VARCHAR(100) NOT NULL,
    task_definition_key VARCHAR(120) NOT NULL,
    task_name VARCHAR(200) NOT NULL,
    action_type VARCHAR(50) NOT NULL,
    performed_by VARCHAR(120) NOT NULL,
    performed_role VARCHAR(120),
    comment VARCHAR(1000),
    idempotency_key VARCHAR(150) NOT NULL UNIQUE,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_wft_instance ON workflow_task_action_log (process_instance_id);
CREATE INDEX idx_wft_task ON workflow_task_action_log (task_id);

CREATE TABLE IF NOT EXISTS workflow_notification (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    application_code VARCHAR(64) NOT NULL,
    process_instance_id VARCHAR(100) NOT NULL,
    task_id VARCHAR(100),
    recipient_user VARCHAR(120),
    recipient_role VARCHAR(80),
    cost_center_code VARCHAR(50),
    title VARCHAR(200) NOT NULL,
    message VARCHAR(1000) NOT NULL,
    read_flag BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_wfn_recipient ON workflow_notification (recipient_user, recipient_role);

-- Semilla de aplicaciones corporativas autorizadas
INSERT INTO workflow_app_registry (application_code, application_name, allowed_process_keys, active)
VALUES
    ('POLIZA_ELECTRONICA', 'Póliza Electrónica Corporativa Rassini', 'EVALUACION_PROVEEDORES,GENERACION_OC,CARGA_FACTURA,REGISTRO_FACTURA', TRUE),
    ('CAPITAL_HUMANO', 'Portal de Capital Humano Rassini', 'SOLICITUD_VACACIONES,AUTORIZACION_TIEMPO', TRUE),
    ('PRESUPUESTOS_CORP', 'Control Presupuestal Corporativo', 'AUTORIZACION_PRESUPUESTAL', TRUE);
