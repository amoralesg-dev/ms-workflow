-- =================================================================================
-- V2__workflow_security_registry.sql
-- Agrega prefijo de permisos y cliente OAuth2 técnico autorizado por aplicación
-- en workflow_app_registry para validación genérica sin acoplamiento a Póliza.
-- =================================================================================

ALTER TABLE workflow_app_registry ADD COLUMN permission_prefix VARCHAR(40) NOT NULL DEFAULT 'APP_';
ALTER TABLE workflow_app_registry ADD COLUMN service_client_id VARCHAR(100);

UPDATE workflow_app_registry
SET permission_prefix = 'POLIZA_',
    service_client_id = 'poliza-electronica-service'
WHERE application_code = 'POLIZA_ELECTRONICA';

UPDATE workflow_app_registry
SET permission_prefix = 'CH_',
    service_client_id = 'capital-humano-service'
WHERE application_code = 'CAPITAL_HUMANO';

UPDATE workflow_app_registry
SET permission_prefix = 'PPTO_',
    service_client_id = 'presupuestos-corp-service'
WHERE application_code = 'PRESUPUESTOS_CORP';
