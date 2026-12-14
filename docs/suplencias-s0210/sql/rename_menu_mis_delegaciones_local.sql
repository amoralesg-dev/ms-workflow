-- ============================================================================
-- PORTAL-WF-01 (SOLO IAM LOCAL): Renombrar etiqueta visible del menú
--   WORKFLOWS_MIS_SUPLENCIAS -> 'Mis delegaciones'
-- Conserva code, route (/workflows/mis-suplencias) y permisos existentes.
-- ============================================================================
UPDATE menus
SET label = 'Mis delegaciones'
WHERE code = 'WORKFLOWS_MIS_SUPLENCIAS'
  AND label <> 'Mis delegaciones';
