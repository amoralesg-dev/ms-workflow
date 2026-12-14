# Sprint 2 — Auditoría y Diseño Reutilizable de Notificaciones (`ms-workflow`)

Este documento audita el estado real de las notificaciones en `ms-workflow` (Fase D) y propone un diseño corporativo reutilizable para **Portal de Empleados** y **Microsoft 365 (correo corporativo)** sin implementar todavía integraciones externas.

---

## 1. Estado Real Auditado

| Componente | Estado Actual | Evidencia en Código | Brecha Identificada |
| :--- | :---: | :--- | :--- |
| Tabla `workflow_notification` | **Implementada** | `V1__workflow_schema.sql:58-72` (`application_code`, `process_instance_id`, `task_id`, `recipient_user`, `recipient_role`, `cost_center_code`, `title`, `message`, `read_flag`, `created_at`). | Carece de `event_type` (`TASK_CREATED`, `APPROVED`, `REJECTED`, `RETURNED`, `COMPLETED`), `idempotency_key` único y columnas de seguimiento de entrega por canal (`email_status`, `sent_at`, `retry_count`). |
| `GET /api/v1/workflows/notifications` | **Implementado** | `WorkflowController.java:143-148`, `WorkflowEngineServiceImpl.java:508-527`. | No soporta paginación, filtro por `readFlag=false`, ni endpoint `PATCH /notifications/{id}/read` para marcar como leída. |
| Generación al crear tareas (`createNotificationsForTasks`) | **Parcial (con bug)** | `WorkflowEngineServiceImpl.java:707-725`. | Filtra `groups.stream().filter(g -> g.startsWith("ROLE_"))`, pero los `candidateGroups` de IAM no tienen prefijo `ROLE_` (ej. `POLIZA_EV_AUT_JEFE_CC`), por lo que cae siempre en `"ROLE_SOLICITANTE"`. |
| Notificaciones de aprobación, rechazo, devolución y fin | **No implementado** | Solo se llama `createNotificationsForTasks` cuando hay `nextTasks`. | Al finalizar (`COMPLETED`) o al rechazar/devolver, el solicitante no recibe notificación de resultado si no se crea una nueva tarea asignada a él. |
| Resolución de correo del destinatario | **No implementado** | `ms-workflow` no consume aún el endpoint S2S de usuarios activos de IAM (`employee-portal`). | Requerido para enviar correos a usuarios que posean un permiso IAM (`candidateGroup`) sin guardar correos locales en `ms-workflow`. |
| Integración con Microsoft 365 (Graph / SMTP) | **No implementado** | Sin dependencias ni adaptadores de correo en `pom.xml`. | Pendiente para fase posterior (debe diseñarse desacoplada vía Outbox). |
| Contador y bandeja "Mis tareas pendientes" en Portal | **Parcial** | Existe `GET /api/v1/workflows/tasks/my-tasks`. | Falta endpoint ligero de resumen/conteo (`GET /tasks/my-tasks/summary`) para el badge del topbar del Portal de Empleados sin descargar variables pesadas. |

---

## 2. Diseño Propuesto Reutilizable (Portal de Empleados + Microsoft 365)

### 2.1 Principios de Diseño
1. **Cero roles ni correos locales en `ms-workflow`**: IAM (`employee-portal`) es la única fuente de verdad de usuarios, permisos y correos electrónicos.
2. **Desacoplamiento mediante Outbox**: La transacción de Flowable (`startInstance` / `completeTask`) **nunca** debe bloquearse ni fallar por indisponibilidad de Microsoft 365.
3. **Prevención de duplicidad**: Cada notificación debe tener un `dedup_key` único (ej. `<processInstanceId>:<taskId>:<eventType>:<recipient>`).

### 2.2 Arquitectura de Notificaciones Propuesta

```mermaid
flowchart LR
    WF["WorkflowEngineServiceImpl<br/>(start / claim / complete)"] -->|"Misma transacción JPA"| DB_NOTIF["workflow_notification<br/>(In-App Portal, dedup_key)"]
    WF -->|"Misma transacción JPA"| DB_OUTBOX["workflow_notification_outbox<br/>(PENDING / SENT / FAILED)"]
    SCHED["NotificationDispatcherScheduler<br/>(Procesamiento asíncrono)"] --> DB_OUTBOX
    SCHED -->|"OAuth2 S2S: consulta<br/>usuarios activos por permiso/CC"| IAM["employee-portal (IAM)"]
    SCHED -->|"Adaptador intercambiable<br/>(Microsoft Graph / SMTP)"| M365["Microsoft 365"]
    PORTAL["Portal de Empleados<br/>(Topbar Badge + Bandeja)"] -->|"GET /tasks/my-tasks/summary<br/>GET /notifications?unreadOnly=true"| API["WorkflowController"]
```

### 2.3 Contratos API Propuestos para el Portal de Empleados (Futuro)
1. **Contador para Topbar (`GET /api/v1/workflows/tasks/my-tasks/summary`)**:
   ```json
   {
     "totalPendingTasks": 5,
     "unreadNotifications": 3,
     "byApplication": [
       { "applicationCode": "POLIZA_ELECTRONICA", "pendingTasks": 4 },
       { "applicationCode": "CAPITAL_HUMANO", "pendingTasks": 1 }
     ]
   }
   ```
2. **Marcar notificación como leída (`PATCH /api/v1/workflows/notifications/{id}/read`)**:
   - Valida que la notificación corresponda al usuario autenticado o a sus permisos IAM y actualiza `read_flag = true`.

### 2.4 Eventos de Notificación Soportados
| Evento | Destinatario | Canal Portal | Canal Correo M365 (Fase Futura) |
| :--- | :--- | :---: | :---: |
| `TASK_ASSIGNED` / `TASK_CREATED` | `assignee` o usuarios con permiso `candidateGroup` (+ filtro CC) | Sí | Sí |
| `TASK_REJECTED` / `TASK_RETURNED` | `requestedBy` (solicitante) con comentario obligatorio | Sí | Sí |
| `PROCESS_COMPLETED` | `requestedBy` (solicitante) | Sí | Sí |
| `TASK_REASSIGNED` | Nuevo `assignee` | Sí | Opcional |
