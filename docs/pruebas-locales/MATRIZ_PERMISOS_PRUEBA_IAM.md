# Matriz de Permisos IAM LOCAL para Pruebas Manuales — `ms-workflow`

> **Política:** No crear usuarios, roles ni permisos en IAM LOCAL sin autorización expresa. Si un usuario existente no posee los permisos listados abajo, marcar el caso correspondiente como **`BLOCKED`**.

---

## 1. Permisos de Endpoint (`@PreAuthorize` en `WorkflowController`)

| Operación | Endpoint | Permisos IAM Aceptados (al menos uno) |
| :--- | :--- | :--- |
| Ver definiciones / instancias / historial / XML / diagrama | `GET /definitions`, `/instances`, `/instances/{id}`, `/history`, `/xml`, `/diagram` | `WORKFLOW_INSTANCIA_VER`, `WORKFLOW_SERVICE_INTERNAL`, `POLIZA_BANDEJA_VER`, `POLIZA_EV_REQUISICION_VER_DETALLE` |
| Iniciar instancia | `POST /instances` | `WORKFLOW_INSTANCIA_INICIAR`, `WORKFLOW_SERVICE_INTERNAL`, `POLIZA_EV_REQUISICION_CREAR` |
| Ver bandeja, resumen, detalle de tarea y notificaciones | `GET /tasks/my-tasks`, `/my-tasks/summary`, `/tasks/{id}`, `/notifications` | `WORKFLOW_TAREA_VER`, `WORKFLOW_SERVICE_INTERNAL`, `POLIZA_BANDEJA_VER` |
| Reclamar / completar tarea | `POST /tasks/{id}/claim`, `/tasks/{id}/complete` | `WORKFLOW_TAREA_COMPLETAR`, `WORKFLOW_SERVICE_INTERNAL`, `POLIZA_BANDEJA_AUTORIZAR` |
| Marcar notificación leída | `PATCH /notifications/{id}/read` | `WORKFLOW_TAREA_VER`, `WORKFLOW_SERVICE_INTERNAL`, `POLIZA_BANDEJA_VER` |

---

## 2. Permisos Funcionales por Aplicación y Recurso (`WorkflowResourceAuthorizationService`)

- **Aislamiento por aplicación (`POLIZA_ELECTRONICA`):** El usuario debe poseer al menos un permiso con prefijo `POLIZA_` (configurado en `workflow_app_registry.permission_prefix`).
- **Auditoría transversal:** `WORKFLOW_ADMIN` (o `ROLE_WORKFLOW_ADMIN`) combinado con `WORKFLOW_INSTANCIA_VER` permite consultar instancias entre aplicaciones, pero **NO** permite completar tareas humanas sin el `candidateGroup` funcional correspondiente.
- **Grupos candidatos de `EVALUACION_PROVEEDORES.bpmn20.xml`:** El usuario que reclame o complete una tarea humana debe coincidir con el `assignee` o pertenecer al `candidateGroup` IAM definido en la actividad BPMN.
- **Usuario negativo (Paso 17 — prueba `403`):** Cualquier usuario autenticado en IAM LOCAL que **NO** tenga permisos con prefijo `POLIZA_` ni `WORKFLOW_ADMIN`.
