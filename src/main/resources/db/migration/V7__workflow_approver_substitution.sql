-- S02-10: Suplencias programadas de aprobadores en ms-workflow
CREATE TABLE IF NOT EXISTS workflow_approver_substitution (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    titular_username VARCHAR(100) NOT NULL,
    substitute_username VARCHAR(100) NOT NULL,
    application_code VARCHAR(64) NULL,
    process_definition_key VARCHAR(128) NULL,
    reason VARCHAR(500) NOT NULL,
    include_pending_tasks BOOLEAN NOT NULL DEFAULT FALSE,
    status VARCHAR(20) NOT NULL,
    starts_at TIMESTAMP NOT NULL,
    ends_at TIMESTAMP NOT NULL,
    cancelled_by VARCHAR(100) NULL,
    cancelled_at TIMESTAMP NULL,
    cancellation_reason VARCHAR(500) NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_wf_sub_titular_status ON workflow_approver_substitution (titular_username, status);
CREATE INDEX idx_wf_sub_substitute_status ON workflow_approver_substitution (substitute_username, status);
CREATE INDEX idx_wf_sub_window ON workflow_approver_substitution (starts_at, ends_at);
