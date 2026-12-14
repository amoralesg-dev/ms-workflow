# Arquitectura de la Demostración — Flowable Dos Pasos (`DEMO_SOLICITUD_DOS_PASOS`)

## Principio de diseño
Esta demostración reutiliza **100% la arquitectura corporativa existente** sin crear microservicios, bases de datos, frontends ni motores paralelos:

```
Postman (OAuth2 PKCE S256 via rassini-postman-test-client)
   │  JWT RS256 (s2_solicitante / s2_autorizador_cc)
   ▼
employee-portal (IAM :8083) ── emite JWT RS256 con sub, roles y permissions
   │
   ▼
ms-workflow (:8085, Flowable 7.2.0) ◄── aplicación registrada: POLIZA_ELECTRONICA
   ├── Proceso: DEMO_SOLICITUD_DOS_PASOS.bpmn20.xml (independiente de EVALUACION_PROVEEDORES)
   ├── Control determinístico: lastAction ('APPROVE' | 'REJECT' | 'RETURN') fijado por backend
   ├── Segregación de funciones: solicitante != autorizador
   ├── Auditoría: ACT_HI_* + workflow_task_action_log
   └── Notificaciones: workflow_notification + workflow_notification_read
```

## Separación de responsabilidades
- **IAM (`employee-portal`)**: identidad, roles y permisos (`POLIZA_EV_REQUISICION_CREAR`, `POLIZA_EV_AUT_JEFE_CC`, `WORKFLOW_TAREA_COMPLETAR`).
- **`ms-workflow`**: motor BPMN genérico; **no** se agregó ninguna lógica específica para `DEMO_SOLICITUD_DOS_PASOS` en `WorkflowEngineServiceImpl`. Únicamente se registró la clave en `workflow_app_registry` mediante `V5__register_demo_solicitud_dos_pasos.sql`.
- **`ms-poliza-electronica`**: actúa como `applicationCode = POLIZA_ELECTRONICA` sin crear tablas de negocio ni alterar contratos existentes.
