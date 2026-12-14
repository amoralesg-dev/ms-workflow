-- =================================================================================
-- V4__workflow_notification_read.sql
-- Estado de lectura individual por usuario para notificaciones compartidas por
-- candidateGroup de IAM, garantizando aislamiento e idempotencia (S02-03).
-- =================================================================================

CREATE TABLE IF NOT EXISTS workflow_notification_read (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    notification_id BIGINT NOT NULL,
    username VARCHAR(120) NOT NULL,
    read_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_wfn_read_notif_user UNIQUE (notification_id, username),
    CONSTRAINT fk_wfn_read_notification FOREIGN KEY (notification_id) REFERENCES workflow_notification(id) ON DELETE CASCADE
);

CREATE INDEX idx_wfn_read_user ON workflow_notification_read (username);
