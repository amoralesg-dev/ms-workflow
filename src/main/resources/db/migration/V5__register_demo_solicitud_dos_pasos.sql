-- Registra el proceso BPMN independiente DEMO_SOLICITUD_DOS_PASOS en workflow_app_registry
-- para POLIZA_ELECTRONICA sin alterar las definiciones ni instancias existentes.
UPDATE workflow_app_registry
SET allowed_process_keys = CONCAT(allowed_process_keys, ',DEMO_SOLICITUD_DOS_PASOS')
WHERE application_code = 'POLIZA_ELECTRONICA'
  AND allowed_process_keys NOT LIKE '%DEMO_SOLICITUD_DOS_PASOS%';
