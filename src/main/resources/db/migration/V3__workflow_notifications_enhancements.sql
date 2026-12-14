-- =================================================================================
-- V3__workflow_notifications_enhancements.sql
-- Agrega event_type, dedup_key (único) y read_at a workflow_notification
-- para soportar eventos corporativos, deduplicación y lectura individual (S02-03).
-- =================================================================================

ALTER TABLE workflow_notification ADD COLUMN event_type VARCHAR(40) NOT NULL DEFAULT 'TASK_ASSIGNED';
ALTER TABLE workflow_notification ADD COLUMN dedup_key VARCHAR(200);
ALTER TABLE workflow_notification ADD COLUMN read_at TIMESTAMP NULL;

CREATE UNIQUE INDEX uq_wfn_dedup_key ON workflow_notification (dedup_key);
CREATE INDEX idx_wfn_read_flag ON workflow_notification (read_flag);
