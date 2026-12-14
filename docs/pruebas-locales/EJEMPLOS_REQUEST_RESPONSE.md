# Ejemplos de Request y Response — `ms-workflow`

Contratos REST reales implementados en `WorkflowController` (`/api/v1/workflows`).  
Todos los endpoints (excepto `/actuator/health` y Swagger UI) requieren `Authorization: Bearer <JWT_IAM_LOCAL>`.

---

## 1. Consultar Definiciones BPMN
**Request:**
```http
GET /api/v1/workflows/definitions?applicationCode=POLIZA_ELECTRONICA&allVersions=false
Authorization: Bearer <JWT>
```
**Response (`200 OK`):**
```json
[
  {
    "id": "EVALUACION_PROVEEDORES:1:...",
    "processDefinitionKey": "EVALUACION_PROVEEDORES",
    "name": "Evaluación de Proveedores",
    "version": 1,
    "deploymentId": "...",
    "resourceName": "EVALUACION_PROVEEDORES.bpmn20.xml",
    "suspended": false,
    "deployedAt": "2026-11-30T11:02:56"
  }
]
```

---

## 2. Iniciar Instancia de Proceso (`StartWorkflowInstanceRequest`)
**Request:**
```http
POST /api/v1/workflows/instances
Authorization: Bearer <JWT>
Content-Type: application/json
X-Correlation-Id: manual-s02-001

{
  "applicationCode": "POLIZA_ELECTRONICA",
  "processDefinitionKey": "EVALUACION_PROVEEDORES",
  "businessKey": "MANUAL-S02-001",
  "businessEntityType": "REQUISICION",
  "businessEntityId": "99001",
  "costCenterCode": "9079",
  "idempotencyKey": "IDEM-MANUAL-S02-001",
  "variables": {}
}
```
**Response (`201 Created`):**
```json
{
  "linkId": 1,
  "applicationCode": "POLIZA_ELECTRONICA",
  "processDefinitionKey": "EVALUACION_PROVEEDORES",
  "processDefinitionVersion": 1,
  "businessKey": "MANUAL-S02-001",
  "processInstanceId": "uuid-instancia",
  "requestedBy": "usuario.iam",
  "status": "ACTIVE",
  "activeTasks": [
    {
      "taskId": "uuid-tarea",
      "taskDefinitionKey": "ut_...",
      "name": "...",
      "allowedActions": ["COMPLETE"]
    }
  ]
}
```

---

## 3. Reclamar y Completar Tarea (`CompleteWorkflowTaskRequest`)
**Claim (`POST /api/v1/workflows/tasks/{taskId}/claim`)** -> `200 OK` (`WorkflowTaskDTO`).

**Complete (`POST /api/v1/workflows/tasks/{taskId}/complete`):**
```json
{
  "action": "APPROVE",
  "comment": "Aprobacion manual validada en S02",
  "idempotencyKey": "IDEM-ACT-001",
  "variables": {}
}
```
> Acciones válidas según actividad: `COMPLETE` o `APPROVE` / `REJECT` / `RETURN` (comentario obligatorio en `REJECT` y `RETURN`; retorna `400 Bad Request` si falta).

---

## 4. Bandeja Personal, Resumen y Notificaciones
- `GET /api/v1/workflows/tasks/my-tasks?applicationCode=POLIZA_ELECTRONICA&page=0&size=20` -> `200 OK` (`List<WorkflowTaskDTO>`)
- `GET /api/v1/workflows/tasks/my-tasks/summary` -> `200 OK`:
```json
{
  "totalPendingTasks": 1,
  "unreadNotifications": 1,
  "tasksByApplication": { "POLIZA_ELECTRONICA": 1 }
}
```
- `GET /api/v1/workflows/notifications?unreadOnly=true&applicationCode=POLIZA_ELECTRONICA&page=0&size=20` -> `200 OK` (`List<WorkflowNotificationDTO>`)
- `PATCH /api/v1/workflows/notifications/{id}/read` -> `200 OK` (`WorkflowNotificationDTO` con `readFlag: true`, idempotente).

---

## 5. Historial, XML, Diagrama y Error `403`
- `GET /api/v1/workflows/instances/{id}/history` -> `200 OK` (`List<WorkflowHistoryItemDTO>`)
- `GET /api/v1/workflows/instances/{id}/xml` -> `200 OK` (`application/xml`)
- `GET /api/v1/workflows/instances/{id}/diagram` -> `200 OK` (`image/png`)
- Acceso no autorizado -> `403 Forbidden`:
```json
{
  "timestamp": "2026-11-30T11:14:15",
  "status": 403,
  "error": "Acceso denegado",
  "message": "Access Denied",
  "path": "/api/v1/workflows/instances/...",
  "correlationId": "..."
}
```
