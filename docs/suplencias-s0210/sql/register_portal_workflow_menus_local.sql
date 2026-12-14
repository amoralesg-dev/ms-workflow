-- ============================================================================
-- PORTAL-WF-01 (SOLO IAM LOCAL): Registro idempotente de menús corporativos
--   Workflows -> Mis aprobaciones (/workflows/mis-aprobaciones)
--   Workflows -> Mis suplencias   (/workflows/mis-suplencias)
-- Asociados al permiso existente WORKFLOW_TAREA_COMPLETAR (sin WORKFLOW_ADMIN).
-- No modifica MFA, roles ni ambientes DEV/QA/PROD.
-- ============================================================================

INSERT INTO menus (code, label, route, icon, parent_id, order_index, application_id, target_type, open_in_new_tab, app_type, auth_type)
SELECT 'WORKFLOWS_ROOT', 'Workflows', NULL, 'pi pi-sitemap', NULL, 80, 1, 'INTERNO', 0, 'INTERNA', 'NONE'
WHERE NOT EXISTS (SELECT 1 FROM menus WHERE code = 'WORKFLOWS_ROOT');

INSERT INTO menus (code, label, route, icon, parent_id, order_index, application_id, target_type, open_in_new_tab, app_type, auth_type)
SELECT 'WORKFLOWS_MIS_APROBACIONES', 'Mis aprobaciones', '/workflows/mis-aprobaciones', 'pi pi-check-square',
       (SELECT id FROM menus WHERE code = 'WORKFLOWS_ROOT' LIMIT 1), 1, 1, 'INTERNO', 0, 'INTERNA', 'NONE'
WHERE NOT EXISTS (SELECT 1 FROM menus WHERE code = 'WORKFLOWS_MIS_APROBACIONES');

INSERT INTO menus (code, label, route, icon, parent_id, order_index, application_id, target_type, open_in_new_tab, app_type, auth_type)
SELECT 'WORKFLOWS_MIS_SUPLENCIAS', 'Mis suplencias', '/workflows/mis-suplencias', 'pi pi-calendar',
       (SELECT id FROM menus WHERE code = 'WORKFLOWS_ROOT' LIMIT 1), 2, 1, 'INTERNO', 0, 'INTERNA', 'NONE'
WHERE NOT EXISTS (SELECT 1 FROM menus WHERE code = 'WORKFLOWS_MIS_SUPLENCIAS');

-- Vincular los 3 menús al permiso existente WORKFLOW_TAREA_COMPLETAR (sin crear roles nuevos)
INSERT INTO permission_menu (permission_id, menu_id)
SELECT p.id, m.id
FROM permissions p
JOIN menus m ON m.code IN ('WORKFLOWS_ROOT', 'WORKFLOWS_MIS_APROBACIONES', 'WORKFLOWS_MIS_SUPLENCIAS')
WHERE p.code = 'WORKFLOW_TAREA_COMPLETAR'
  AND NOT EXISTS (
      SELECT 1 FROM permission_menu pm WHERE pm.permission_id = p.id AND pm.menu_id = m.id
  );
