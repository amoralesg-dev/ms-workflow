# Sprint 2 — Validación de Arquitectura (`ms-workflow`)

**Fecha:** 2026-11-30  
**Repositorio:** `C:\workspace\ms-workflow` (rama `dev`)

---

## 1. Matriz de Validación Arquitectónica (Fase G)

| # | Criterio Arquitectónico | Estado | Evidencia |
| :---: | :--- | :---: | :--- |
| 1 | El núcleo de `ms-workflow` no depende de nombres de procesos particulares | **CUMPLE** | `WorkflowEngineServiceImpl` opera con variables estándar (`approved`, `lastAction`, `lastTaskKey`, `lastPerformedBy`) y `WorkflowAppRegistry` en BD. |
| 2 | `LegacyEvaluacionProveedoresGatewayAdapter` está aislado y documentado | **CUMPLE** | Clase dedicada `LegacyEvaluacionProveedoresGatewayAdapter.java` desacoplada del núcleo; retirable cuando `EVALUACION_PROVEEDORES` migre a `${approved}`. |
| 3 | Usuarios, permisos y roles corporativos permanecen bajo IAM | **CUMPLE** | Sin tablas locales de usuarios/roles; autorización basada en JWT OIDC / `WorkflowResourceAuthorizationService` y `candidateGroups` de IAM. |
| 4 | Catálogos comerciales no se almacenan en `ms-workflow` | **CUMPLE** | Solo 5 tablas corporativas de control de workflow (`workflow_app_registry`, `workflow_instance_link`, `workflow_task_action_log`, `workflow_notification`, `workflow_notification_read`). |
| 5 | Una aplicación puede integrar un nuevo BPMN sin modificar `WorkflowEngineServiceImpl` | **CUMPLE** | Demostrado con `SOLICITUD_VACACIONES_TEST` y `SOLICITUD_VACACIONES` v1/v2 sin agregar lógica Java específica. |
| 6 | Los contratos REST existentes mantienen compatibilidad | **CUMPLE** | Todos los endpoints `/api/v1/workflows/**` conservan rutas, DTOs y semántica HTTP; extensiones retrocompatibles (`allVersions`, paginación, `summary`). |
| 7 | `EVALUACION_PROVEEDORES` sigue funcionando en sus dos rutas | **CUMPLE** | `WorkflowIntegrationTest` (`2/2 PASS`) y despliegue validado en MySQL `8.0.45` con BPMN-DI (`HAS_GRAPHICAL_NOTATION_ = 1`). |
| 8 | Sin secretos productivos en archivos versionables | **CUMPLE** | Propiedades sensibles externalizadas por variables de entorno (`DB_PASSWORD`, `IAM_JWT_SECRET`, `WORKFLOW_SERVICE_API_KEY`); sin contraseñas reales en Git. |

---

## 2. Contratos REST Validados

- `GET /api/v1/workflows/definitions?applicationCode=&allVersions=`
- `POST /api/v1/workflows/instances` (con `X-Correlation-Id` e `idempotencyKey`)
- `GET /api/v1/workflows/instances/{id}`, `/history`, `/xml`, `/diagram`
- `GET /api/v1/workflows/tasks/my-tasks`, `/my-tasks/summary`, `/tasks/{id}`
- `POST /api/v1/workflows/tasks/{id}/claim`, `/tasks/{id}/complete`
- `GET /api/v1/workflows/notifications`, `PATCH /api/v1/workflows/notifications/{id}/read`

---

## 3. Riesgos Residuales Controlados

1. **Integración externa de notificaciones (Microsoft 365 / correo):** Fuera de alcance de Sprint 2; las notificaciones internas persisten de forma atómica y deduplicada, listas para consumo futuro.
2. **Retiro del adaptador legacy de `EVALUACION_PROVEEDORES`:** Planificado cuando Póliza Electrónica actualice su BPMN a variables estándar `${approved}`.
3. **Longitud de `performed_role` (`VARCHAR(120)`):** Mitigada con truncado seguro en `WorkflowEngineServiceImpl`; en Sprint 3 se puede evaluar ampliar la columna o almacenar únicamente el `candidateGroup` emparejado.
