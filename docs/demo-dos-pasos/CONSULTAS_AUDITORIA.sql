-- ============================================================================
-- CONSULTAS DE AUDITORÍA (SOLO LECTURA) — DEMO_SOLICITUD_DOS_PASOS
-- Reconstrucción completa de una instancia Flowable 7.2.0 + ms-workflow
-- Reemplazar @BUSINESS_KEY o @PROC_INST_ID con el folio/instancia a auditar.
-- ============================================================================

SET @BUSINESS_KEY = 'DEMO-2PASOS-001';

-- 1. Resumen de la instancia de proceso (ACT_HI_PROCINST)
SELECT
    p.PROC_INST_ID_          AS process_instance_id,
    p.BUSINESS_KEY_          AS business_key,
    p.PROC_DEF_ID_           AS process_definition_id,
    p.START_USER_ID_         AS start_user,
    p.START_TIME_            AS start_time,
    p.END_TIME_              AS end_time,
    p.DURATION_              AS duration_ms,
    p.END_ACT_ID_            AS end_activity_id,
    CASE WHEN p.END_TIME_ IS NULL THEN 'ACTIVE' ELSE 'COMPLETED' END AS estado_final
FROM ACT_HI_PROCINST p
WHERE p.BUSINESS_KEY_ = @BUSINESS_KEY
ORDER BY p.START_TIME_ DESC;

-- 2. Traza cronológica completa: actividades, gateways, usuario, acción y comentarios
SELECT
    a.PROC_INST_ID_          AS process_instance_id,
    a.ACT_ID_                AS actividad_id,
    a.ACT_NAME_              AS actividad_nombre,
    a.ACT_TYPE_              AS tipo_actividad,
    COALESCE(l.performed_by, t.ASSIGNEE_, a.ASSIGNEE_) AS usuario_ejecutor,
    l.action_type            AS accion_realizada,
    l.comment                AS comentario,
    a.START_TIME_            AS fecha_inicio,
    a.END_TIME_              AS fecha_fin,
    a.DURATION_              AS duracion_ms,
    CASE WHEN a.ACT_TYPE_ = 'exclusiveGateway' THEN a.ACT_ID_ ELSE NULL END AS gateway_recorrido
FROM ACT_HI_ACTINST a
JOIN ACT_HI_PROCINST p ON p.PROC_INST_ID_ = a.PROC_INST_ID_
LEFT JOIN ACT_HI_TASKINST t ON t.ID_ = a.TASK_ID_
LEFT JOIN workflow_task_action_log l ON l.task_id = a.TASK_ID_
WHERE p.BUSINESS_KEY_ = @BUSINESS_KEY
ORDER BY a.START_TIME_ ASC, a.ID_ ASC;

-- 3. Bitácora de acciones humanas (workflow_task_action_log)
SELECT
    l.process_instance_id,
    l.task_id,
    l.task_definition_key,
    l.task_name,
    l.action_type,
    l.performed_by,
    l.performed_role,
    l.comment,
    l.idempotency_key,
    l.created_at
FROM workflow_task_action_log l
JOIN ACT_HI_PROCINST p ON p.PROC_INST_ID_ = l.process_instance_id
WHERE p.BUSINESS_KEY_ = @BUSINESS_KEY
ORDER BY l.created_at ASC;

-- 4. Notificaciones generadas y estado de lectura (workflow_notification + workflow_notification_read)
SELECT
    n.id                     AS notification_id,
    n.process_instance_id,
    n.task_id,
    n.event_type,
    n.recipient_user,
    n.recipient_role,
    n.title,
    n.message,
    n.created_at,
    r.username               AS leido_por,
    r.read_at                AS fecha_lectura
FROM workflow_notification n
JOIN ACT_HI_PROCINST p ON p.PROC_INST_ID_ = n.process_instance_id
LEFT JOIN workflow_notification_read r ON r.notification_id = n.id
WHERE p.BUSINESS_KEY_ = @BUSINESS_KEY
ORDER BY n.created_at ASC;
