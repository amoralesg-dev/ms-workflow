-- S02-09: Delegación temporal, reasignación administrativa y trazabilidad de suplencia en ms-workflow
CREATE TABLE IF NOT EXISTS workflow_task_delegation (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    task_id VARCHAR(64) NOT NULL,
    process_instance_id VARCHAR(64) NOT NULL,
    process_definition_key VARCHAR(128) NOT NULL,
    application_code VARCHAR(64) NOT NULL,
    delegation_type VARCHAR(20) NOT NULL,
    original_owner VARCHAR(100) NULL,
    delegated_to VARCHAR(100) NOT NULL,
    authorized_by VARCHAR(100) NOT NULL,
    reason VARCHAR(500) NOT NULL,
    status VARCHAR(20) NOT NULL,
    starts_at TIMESTAMP NOT NULL,
    expires_at TIMESTAMP NULL,
    revoked_by VARCHAR(100) NULL,
    revoked_at TIMESTAMP NULL,
    revocation_reason VARCHAR(500) NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_wf_delegation_task_status ON workflow_task_delegation (task_id, status);
CREATE INDEX idx_wf_delegation_proc_inst ON workflow_task_delegation (process_instance_id);
CREATE INDEX idx_wf_delegation_delegate ON workflow_task_delegation (delegated_to, status);
