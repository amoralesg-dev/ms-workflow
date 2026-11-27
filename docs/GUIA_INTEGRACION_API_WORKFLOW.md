# Guía de Integración API REST — `ms-workflow`

Esta guía documenta exclusivamente los **11 endpoints REST** implementados en `WorkflowController` (`/api/v1/workflows`), su seguridad, contratos JSON, reglas de idempotencia y manejo de errores.

- **URL Base Local**: `http://localhost:8085`
- **Swagger UI**: `http://localhost:8085/swagger-ui.html`
- **OpenAPI JSON**: `http://localhost:8085/v3/api-docs`

---

## 1. Seguridad, Autenticación y Permisos

### 1.1 Modos de Autenticación Soportados
1. **Usuario corporativo / OAuth2 Bearer JWT** *(recomendado para frontends y acciones humanas)*:
   - Header: `Authorization: Bearer <access_token_jwt>`
   - Firma validada vía JWKS del IAM corporativo (`OIDC_JWK_SET_URI`).
   - Claims procesados por `CustomJwtAuthenticationConverter`: `sub`, `roles`, `authorities`, `permissions`, `costCenterCode` (o `bu`).
2. **Comunicación S2S mediante API Key** *(solo consultas técnicas o inicio de instancias)*:
   - Header: `X-Service-Api-Key: <WORKFLOW_SERVICE_API_KEY>` (solo actúa si no hay header `Authorization: Bearer`).
   - Fija la identidad a `SYSTEM_SERVICE` con authorities `ROLE_SERVICE` y `WORKFLOW_SERVICE_INTERNAL`.
   - **Restricción de seguridad**: Una identidad técnica (`ROLE_SERVICE` únicamente) **no puede completar tareas humanas** (`POST /tasks/{id}/complete` devuelve `403 Forbidden`).

### 1.2 Endpoints Públicos (sin token)
- `/swagger-ui/**`, `/swagger-ui.html`, `/v3/api-docs/**`, `/api-docs/**`
- `/actuator/health`, `/actuator/info`, `/actuator/prometheus`

---

## 2. Catálogo de Endpoints REST (`/api/v1/workflows`)

![Ciclo de Integración API REST de ms-workflow](diagramas/integracion_api_workflow.png)

> Versión vectorial escalable: [integracion_api_workflow.svg](diagramas/integracion_api_workflow.svg)

| Método | Ruta | Propósito | Authorities Permitidas (`@PreAuthorize`) |
| :---: | :--- | :--- | :--- |
| `GET` | `/api/v1/workflows/definitions` | Listar definiciones BPMN (`latestVersion`), filtrable por `applicationCode`. | `WORKFLOW_INSTANCIA_VER`, `WORKFLOW_SERVICE_INTERNAL`, `POLIZA_BANDEJA_VER`, `POLIZA_EV_REQUISICION_VER_DETALLE` |
| `POST` | `/api/v1/workflows/instances` | Iniciar instancia de proceso BPMN (`201 Created`). | `WORKFLOW_INSTANCIA_INICIAR`, `WORKFLOW_SERVICE_INTERNAL`, `POLIZA_EV_REQUISICION_CREAR` |
| `GET` | `/api/v1/workflows/instances` | Listar instancias por `applicationCode` (obligatorio) y opcionalmente `businessEntityType` + `businessEntityId`. | `WORKFLOW_INSTANCIA_VER`, `WORKFLOW_SERVICE_INTERNAL`, `POLIZA_BANDEJA_VER`, `POLIZA_EV_REQUISICION_VER_DETALLE` |
| `GET` | `/api/v1/workflows/instances/{id}` | Obtener detalle, variables y tareas activas de una instancia. | `WORKFLOW_INSTANCIA_VER`, `WORKFLOW_SERVICE_INTERNAL`, `POLIZA_BANDEJA_VER`, `POLIZA_EV_REQUISICION_VER_DETALLE` |
| `GET` | `/api/v1/workflows/instances/{id}/history` | Obtener historial cronológico de actividades y acciones ejecutadas. | `WORKFLOW_INSTANCIA_VER`, `WORKFLOW_SERVICE_INTERNAL`, `POLIZA_BANDEJA_VER`, `POLIZA_EV_REQUISICION_VER_DETALLE` |
| `GET` | `/api/v1/workflows/instances/{id}/diagram` | Descargar imagen `image/png` del diagrama BPMN con nodos activos resaltados. | `WORKFLOW_INSTANCIA_VER`, `WORKFLOW_SERVICE_INTERNAL`, `POLIZA_BANDEJA_VER`, `POLIZA_EV_REQUISICION_VER_DETALLE` |
| `GET` | `/api/v1/workflows/instances/{id}/xml` | Descargar definición `application/xml` BPMN 2.0 de la instancia. | `WORKFLOW_INSTANCIA_VER`, `WORKFLOW_SERVICE_INTERNAL`, `POLIZA_BANDEJA_VER`, `POLIZA_EV_REQUISICION_VER_DETALLE` |
| `GET` | `/api/v1/workflows/tasks/my-tasks` | Consultar tareas pendientes del usuario autenticado (filtros opcionales `costCenterCode`, `applicationCode`). | `WORKFLOW_TAREA_VER`, `WORKFLOW_SERVICE_INTERNAL`, `POLIZA_BANDEJA_VER` |
| `GET` | `/api/v1/workflows/tasks/{id}` | Consultar detalle de una tarea activa. | `WORKFLOW_TAREA_VER`, `WORKFLOW_SERVICE_INTERNAL`, `POLIZA_BANDEJA_VER` |
| `POST` | `/api/v1/workflows/tasks/{id}/claim` | Reclamar una tarea pendiente para el usuario autenticado. | `WORKFLOW_TAREA_COMPLETAR`, `WORKFLOW_SERVICE_INTERNAL`, `POLIZA_BANDEJA_AUTORIZAR` |
| `POST` | `/api/v1/workflows/tasks/{id}/complete` | Completar o ejecutar acción (`COMPLETE`, `APPROVE`, `REJECT`, `RETURN`) sobre una tarea. | `WORKFLOW_TAREA_COMPLETAR`, `WORKFLOW_SERVICE_INTERNAL`, `POLIZA_BANDEJA_AUTORIZAR` |
| `GET` | `/api/v1/workflows/notifications` | Consultar notificaciones generadas para el usuario o sus roles. | `WORKFLOW_TAREA_VER`, `WORKFLOW_SERVICE_INTERNAL`, `POLIZA_BANDEJA_VER` |

---

## 3. Ejemplos Reales de Request y Response

### 3.1 Iniciar una Instancia (`POST /api/v1/workflows/instances`)
**Request:**
```json
{
  "applicationCode": "POLIZA_ELECTRONICA",
  "processDefinitionKey": "EVALUACION_PROVEEDORES",
  "businessKey": "REQ-2026-0001",
  "businessEntityType": "REQUISICION_EVALUACION",
  "businessEntityId": "101",
  "idempotencyKey": "POLIZA_ELECTRONICA:EVALUACION_PROVEEDORES:REQUISICION_EVALUACION:101",
  "costCenterCode": "9079",
  "variables": {
    "existeContrato": true,
    "montoTotal": 45000.00
  }
}
```

**Response (`201 Created`):**
```json
{
  "linkId": 1,
  "applicationCode": "POLIZA_ELECTRONICA",
  "processDefinitionKey": "EVALUACION_PROVEEDORES",
  "processDefinitionVersion": 1,
  "businessKey": "REQ-2026-0001",
  "businessEntityType": "REQUISICION_EVALUACION",
  "businessEntityId": "101",
  "processInstanceId": "7d1a2c3e-...",
  "requestedBy": "solicitante1",
  "costCenterCode": "9079",
  "status": "ACTIVE",
  "currentActivityId": "ut_identifica_necesidad",
  "currentActivityName": "Identifica Necesidad",
  "variables": {
    "applicationCode": "POLIZA_ELECTRONICA",
    "businessKey": "REQ-2026-0001",
    "businessEntityType": "REQUISICION_EVALUACION",
    "businessEntityId": "101",
    "requestedBy": "solicitante1",
    "costCenterCode": "9079",
    "existeContrato": true,
    "montoTotal": 45000.0
  },
  "activeTasks": [
    {
      "taskId": "8a2b3c4d-...",
      "processInstanceId": "7d1a2c3e-...",
      "processDefinitionKey": "EVALUACION_PROVEEDORES",
      "applicationCode": "POLIZA_ELECTRONICA",
      "businessKey": "REQ-2026-0001",
      "taskDefinitionKey": "ut_identifica_necesidad",
      "name": "Identifica Necesidad",
      "assignee": "solicitante1",
      "candidateGroups": ["POLIZA_EV_REQUISICION_CREAR"],
      "costCenterCode": "9079",
      "allowedActions": ["COMPLETE"]
    }
  ]
}
```

### 3.2 Consultar Mis Tareas (`GET /api/v1/workflows/tasks/my-tasks?applicationCode=POLIZA_ELECTRONICA&costCenterCode=9079`)
Retorna una lista de `WorkflowTaskDTO` filtrada por:
1. `applicationCode` y `costCenterCode` (si se envían).
2. Si la tarea tiene `assignee`, debe coincidir con el usuario autenticado.
3. El usuario debe poseer al menos una authority que coincida con `candidateGroups`.

### 3.3 Completar o Aprobar una Tarea (`POST /api/v1/workflows/tasks/{id}/complete`)
**Request (Aprobación):**
```json
{
  "action": "APPROVE",
  "comment": "Validación de presupuesto y proveedor correcta",
  "idempotencyKey": "task-8a2b3c4d:jefe_cc:APPROVE",
  "variables": {}
}
```
**Request (Rechazo — `comment` obligatorio):**
```json
{
  "action": "REJECT",
  "comment": "Falta adjuntar cotización actualizada del proveedor B",
  "idempotencyKey": "task-8a2b3c4d:jefe_cc:REJECT"
}
```
**Response (`200 OK`)**: Retorna el `WorkflowInstanceDTO` actualizado con la siguiente actividad activa (`status: "ACTIVE"`) o finalizado (`status: "COMPLETED"`, `currentActivityName: "Finalizado"`).

### 3.4 Consultar Historial (`GET /api/v1/workflows/instances/{id}/history`)
Retorna una lista cronológica de `WorkflowHistoryItemDTO` (excluyendo `sequenceFlow`) combinando `ACT_HI_ACTINST` de Flowable con la bitácora `workflow_task_action_log` (`actionType`, `performedBy`, `performedRole`, `comment`, `startTime`, `endTime`, `durationInMillis`). Las `serviceTask` reportan `actionType: "AUTO_EXECUTED"`.

---

## 4. Idempotencia y Manejo de Errores

### 4.1 Reglas de Idempotencia
1. **Inicio de instancia (`startInstance`)**:
   - Si no se envía `idempotencyKey`, se genera automáticamente como `<appCode>:<procKey>:<businessEntityType>:<businessEntityId>`.
   - Si ya existe un registro en `workflow_instance_link` con esa `idempotency_key` **o** ya existe una instancia `ACTIVE` para la misma aplicación + entidad + `processDefinitionKey`, **no se duplica la instancia**; se retorna la existente.
2. **Completado de tarea (`completeTask`)**:
   - Si no se envía `idempotencyKey`, se genera como `<taskId>:<username>:<ACTION>`.
   - Si la clave ya existe en `workflow_task_action_log` o la tarea ya fue completada, el motor lanza `DuplicateActionException` (`409 Conflict`).

### 4.2 Contrato Uniforme de Errores (`ApiErrorResponse`)
Todos los errores HTTP devuelven el header `X-Correlation-Id` y el siguiente formato JSON:

```json
{
  "timestamp": "2026-11-27T10:30:00",
  "status": 409,
  "error": "Conflicto de concurrencia o idempotencia",
  "message": "Acción duplicada detectada para la tarea 8a2b3c4d-...",
  "path": "/api/v1/workflows/tasks/8a2b3c4d-.../complete",
  "correlationId": "c9f1a2b3-...",
  "details": []
}
```

| Código HTTP | Causa Típica |
| :---: | :--- |
| `400 Bad Request` | Error de validación (`@Valid`), acción no permitida para la tarea, comentario faltante en `REJECT`/`RETURN`, definición suspendida. |
| `401 Unauthorized` | Token JWT ausente, expirado o con firma/issuer inválido. |
| `403 Forbidden` | Falta de permiso en `@PreAuthorize`, aplicación no registrada/autorizada en `workflow_app_registry`, violación de segregación de funciones o intento de completar tarea humana con identidad técnica `ROLE_SERVICE`. |
| `404 Not Found` | Definición BPMN, instancia o tarea no encontrada. |
| `409 Conflict` | Acción duplicada (`DuplicateActionException`), tarea ya reclamada por otro usuario o conflicto de bloqueo optimista (`OptimisticLockingFailureException`). |
| `500 Internal Server Error` | Error no controlado (registrado en log con `correlationId`). |
