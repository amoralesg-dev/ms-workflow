# Sprint 2 — Resultado de Pruebas Integrales (`ms-workflow`)

**Fecha:** 2026-11-30  
**Repositorio:** `C:\workspace\ms-workflow` (rama `dev`)  
**Stack:** Java 21, Spring Boot 3.4.3, Flowable 7.2.0, Flyway V1–V4, H2 (perfil `test`) y MySQL 8.0.45 (`rassini_workflow_s0201_test`)

---

## 1. Evidencia de Ejecución (`BUILD SUCCESS`)

Comando ejecutado: `mvn test -Dspring.profiles.active=test`

| Clase de Prueba | Tests | Failures | Errors | Skipped | Estado |
| :--- | :---: | :---: | :---: | :---: | :---: |
| `WorkflowConcurrencyAndIdempotencyTest` | 6 | 0 | 0 | 0 | **PASS** |
| `WorkflowGeneralizationAndVersioningTest` | 2 | 0 | 0 | 0 | **PASS** |
| `WorkflowIntegrationTest` | 2 | 0 | 0 | 0 | **PASS** |
| `WorkflowNotificationsAndSummaryTest` | 1 | 0 | 0 | 0 | **PASS** |
| `WorkflowSecurityIntegrationTest` | 10 | 0 | 0 | 0 | **PASS** |
| `WorkflowSyntheticEndToEndTest` | 4 | 0 | 0 | 0 | **PASS** |
| `WorkflowTransactionalIntegrityTest` | 2 | 0 | 0 | 0 | **PASS** |
| **TOTAL** | **27** | **0** | **0** | **0** | **`BUILD SUCCESS`** |

---

## 2. Procesos BPMN Ejecutados y Validados

1. **`EVALUACION_PROVEEDORES.bpmn20.xml`** (`src/main/resources/processes/`):
   - Desplegado en H2 y MySQL `8.0.45` (`HAS_GRAPHICAL_NOTATION_ = 1`, BPMN-DI integrado).
   - Validadas sus dos rutas funcionales (`APPROVE` y `REJECT`/`RETURN`) sin regresiones (`WorkflowIntegrationTest`).
2. **`SOLICITUD_VACACIONES_TEST.bpmn20.xml`** (`src/test/resources/processes/` — exclusivo de pruebas, nunca empaquetado en producción):
   - Flujo completo: `start_vac` -> `ut_captura_solicitud` (`COMPLETE`) -> `ut_aprobacion_jefe` (`APPROVE`/`REJECT`/`RETURN`, `candidateGroups="SYN_VAC_AUT_JEFE"`) -> `gw_decision_jefe` -> `end_aprobado` / `end_rechazado` / ciclo de devolución a `ut_captura_solicitud`.
   - Incluye BPMN-DI validado vía `GET /instances/{id}/diagram`.
3. **`SOLICITUD_VACACIONES` v1 / v2** (`WorkflowGeneralizationAndVersioningTest`):
   - Validación de coexistencia `v1`/`v2` sin afectar instancias activas de `v1`.

---

## 3. Cobertura por Dimensión

- **Motor genérico (Fase B):** Registro/consulta de definiciones, inicio REST con `X-Correlation-Id`, `COMPLETE`/`APPROVE`/`REJECT`/`RETURN`, comentario obligatorio en `REJECT`/`RETURN` (`400`), sobrescritura determinística de `approved`/`lastAction`/`lastPerformedBy` (prevención de manipulación del cliente), historial, XML, diagrama PNG y versionado `v1 -> v2`.
- **Seguridad corporativa (Fase C):** Aislamiento entre `APP_CAPITAL_HUMANO_SYN` y `APP_FINANZAS_SYN` (`403` en `/instances/{id}`, `/history`, `/xml`, `/diagram`, `/tasks/{id}`), rechazo a usuarios sin permisos (`403`), rechazo a `requestedBy` sin permisos vigentes (`403`), bloqueo de escalamiento vía headers `X-Acting-*`, protección de `SYSTEM_SERVICE`, acceso controlado de `WORKFLOW_ADMIN` (`200`).
- **Notificaciones (Fase D):** Eventos `TASK_ASSIGNED`, `TASK_RETURNED`, `TASK_REJECTED`, `PROCESS_COMPLETED`; lectura individual por usuario en `candidateGroup` (`workflow_notification_read`); `PATCH /notifications/{id}/read` idempotente; contadores `totalPendingTasks` y `unreadNotifications`; ocultamiento de tarea reclamada para otros miembros del grupo; aislamiento por `applicationCode`; rollback atómico con Flowable.
- **Concurrencia y recuperación (Fase E):** Pruebas multihilo reales (`ExecutorService` + `CountDownLatch`) para `startInstance` con igual `idempotencyKey`, doble aprobación simultánea, `claim` concurrente, `REJECT` vs `RETURN` concurrente (verificando `FlowableOptimisticLockingException` y 1 solo registro en `workflow_task_action_log`), lectura concurrente de notificaciones y rollback atómico de Flowable + JPA sin huérfanos.
- **MySQL 8.0.45 (Fase F):** 1er y 2do arranque limpios en `rassini_workflow_s0201_test` (`utf8mb4_unicode_ci`), Flyway `V1`–`V4` (`success = 1`), `51` tablas (`39 ACT_*`, `6 FLW_*`, `5 workflow_*`, `1 flyway_schema_history`), `nullCatalogMeansCurrent=true` validado en `application-local.yml`.

---

## 4. Defectos Detectados y Corregidos en `S02-06`

| Severidad | Defecto | Causa Raíz | Corrección |
| :---: | :--- | :--- | :--- |
| **Alta** | `HTTP 500` al completar tarea con usuarios IAM con 5+ permisos | `workflow_task_action_log.performed_role` (`VARCHAR(120)`) se desbordaba al concatenar todos los roles del JWT | `truncatePerformedRole(...)` en `WorkflowEngineServiceImpl.java` (límite seguro 120 chars). |
| **Alta** (detectado en `S02-01`) | Flowable intentaba hacer `upgrade` en esquema vacío en MySQL 8 | Falta de `nullCatalogMeansCurrent=true` en URL JDBC de `application-local.yml` | Agregado `&nullCatalogMeansCurrent=true` en `application-local.yml`. |

- **Defectos abiertos pendientes:** `0`.
