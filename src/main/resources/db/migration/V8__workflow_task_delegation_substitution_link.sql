-- S02-10: Vincula cada delegación de tarea generada por suplencia programada con su substitution_id
ALTER TABLE workflow_task_delegation
    ADD COLUMN substitution_id BIGINT NULL;

CREATE INDEX idx_wf_del_substitution_status
    ON workflow_task_delegation (substitution_id, status);
