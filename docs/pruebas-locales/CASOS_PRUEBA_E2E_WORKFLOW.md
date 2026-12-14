# Casos de Prueba E2E y Separación de Evidencias — `ms-workflow`

**Base aislada MySQL:** `rassini_workflow_s0201_test` | **Perfil H2:** `test`

---

## A. Evidencia de Pruebas Automatizadas en H2 (`27/27 PASS — BUILD SUCCESS`)

| ID | Objetivo | Usuario / Permiso | Endpoint / Servicio | Esperado | Obtenido | Estado | Evidencia | Requisito |
| :--- | :--- | :--- | :--- | :--- | :--- | :---: | :--- | :--- |
| **H2-01** | Flujo completo `EVALUACION_PROVEEDORES` (aprobación y rechazo) | `test_demo` / grupos `POLIZA_*` | `WorkflowIntegrationTest` | 2 rutas completas | `2/2 PASS` | **PASS** | `mvn test` | S02-02 / S02-06 |
| **H2-02** | Motor genérico + versionado `v1/v2` + sin fallback `"9079"` | `empleado.uno` / `CH_VAC_*` | `WorkflowGeneralizationAndVersioningTest` | `v1` y `v2` coexisten, `costCenterCode=null` | `2/2 PASS` | **PASS** | `mvn test` | S02-02 |
| **H2-03** | Seguridad, IDOR, `SYSTEM_SERVICE`, `X-Acting-*` y `@Value` | Varios + `WORKFLOW_ADMIN` | `WorkflowSecurityIntegrationTest` | `401`/`403` en accesos indebidos | `10/10 PASS` | **PASS** | `mvn test` | S02-04 |
| **H2-04** | Notificaciones por `candidateGroup` y lectura individual | 2 usuarios mismo grupo | `WorkflowNotificationsAndSummaryTest` | Lectura independiente + contadores exactos | `1/1 PASS` | **PASS** | `mvn test` | S02-03 |
| **H2-05** | Concurrencia real (`startInstance`, doble aprobación, `claim`, `read`) | Hilos concurrentes | `WorkflowConcurrencyAndIdempotencyTest` | 0 duplicados, `409` controlado | `6/6 PASS` | **PASS** | `mvn test` | S02-05 |
| **H2-06** | Rollback atómico Flowable + `workflow_notification` | Simulación fallo post-notificación | `WorkflowTransactionalIntegrityTest` | 0 notificaciones huérfanas tras rollback | `2/2 PASS` | **PASS** | `mvn test` | S02-01 |
| **H2-07** | Proceso sintético `SOLICITUD_VACACIONES_TEST` (E2E, 2 apps, `REJECT` vs `RETURN`) | `SYN_VAC_*`, `SYN_FIN_*`, `WORKFLOW_ADMIN` | `WorkflowSyntheticEndToEndTest` | `4/4 PASS` + truncado seguro `performed_role` | `4/4 PASS` | **PASS** | `mvn test` | S02-06 |

---

## B. Evidencia de Pruebas en MySQL 8.0.45 Real (`rassini_workflow_s0201_test`)

| ID | Objetivo | Usuario / Permiso | Operación | Esperado | Obtenido | Estado | Evidencia | Requisito |
| :--- | :--- | :--- | :--- | :--- | :--- | :---: | :--- | :--- |
| **MYSQL-01** | 1er arranque limpio con Flyway `V1`–`V4` y `nullCatalogMeansCurrent=true` | `workflow_app@%` | `java -jar ms-workflow.jar` (`APP_PORT=18085`) | `V1`–`V4` `success=1`, `51` tablas, `UP` | `UP`, `51` tablas (`39 ACT_*`, `6 FLW_*`, `5 workflow_*`, `1 flyway`) | **PASS** | Log arranque 1 + SQL | S02-01 |
| **MYSQL-02** | 2do arranque idempotente sin reaplicar migraciones | `workflow_app@%` | `java -jar ms-workflow.jar` (`APP_PORT=18085`) | `No migration necessary`, `UP` | `UP` en `9.299 s` | **PASS** | Log arranque 2 | S02-01 |
| **MYSQL-03** | Despliegue BPMN-DI `EVALUACION_PROVEEDORES` y exclusión de sintético | `workflow_app@%` | `ACT_RE_PROCDEF` + `jar tf` | Solo `EVALUACION_PROVEEDORES` (`HAS_GRAPHICAL_NOTATION_=1`) | Confirmado en BD y JAR | **PASS** | Query `ACT_RE_PROCDEF` | S02-01 / S02-06 |

---

## C. Evidencia de Pruebas contra IAM LOCAL Real (`http://localhost:8083/employee-portal`)

> **Nota de transparencia:** Ninguna prueba de esta sección ha sido simulada ni declarada como `PASS` automáticamente. Quedan listas para ejecución manual por el responsable con tokens reales de IAM LOCAL.

| ID | Objetivo | Usuario / Permiso Requerido | Endpoint | Esperado | Obtenido | Estado | Evidencia | Requisito |
| :--- | :--- | :--- | :--- | :--- | :--- | :---: | :--- | :--- |
| **IAM-01** | Validación de JWT real de IAM LOCAL en `GET /definitions` | Usuario con `WORKFLOW_INSTANCIA_VER` o `POLIZA_BANDEJA_VER` | `GET /api/v1/workflows/definitions` | `200 OK` | Pendiente ejecución manual | **PENDIENTE** | Ejecutar script `02` | S02-04 |
| **IAM-02** | Inicio y ejecución E2E de `EVALUACION_PROVEEDORES` con usuarios reales | Solicitante + Aprobador con `POLIZA_*` | `POST /instances`, `/tasks/{id}/claim`, `/complete` | `201` / `200`, historial y diagrama PNG | Pendiente ejecución manual | **PENDIENTE** | Ejecutar scripts `03`–`06` | S02-02 / S02-03 |
| **IAM-03** | Denegación `403` con usuario real sin permisos sobre la aplicación | Usuario autenticado sin `POLIZA_*` ni `WORKFLOW_ADMIN` | `GET /api/v1/workflows/instances/{id}` | `403 Forbidden` | Pendiente ejecución manual | **PENDIENTE** | Paso 17 de la guía | S02-04 |

---

## D. Pruebas Manuales Pendientes de Ejecución por el Usuario

- Pasos 1 al 17 de [GUIA_PRUEBA_MANUAL_WORKFLOW.md](GUIA_PRUEBA_MANUAL_WORKFLOW.md) sobre `http://localhost:18085` y `rassini_workflow_s0201_test`.
- Si algún usuario en IAM LOCAL carece de permisos suficientes, marcar `IAM-01` / `IAM-02` como **`BLOCKED`** y documentar el permiso faltante usando [MATRIZ_PERMISOS_PRUEBA_IAM.md](MATRIZ_PERMISOS_PRUEBA_IAM.md).
