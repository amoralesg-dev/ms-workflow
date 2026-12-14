# Sprint 2 — Auditoría Técnica Inicial de `ms-workflow`

- **Repositorio**: `C:\workspace\ms-workflow` (Git LOCAL, rama `dev`)
- **Commits auditados**:
  - `78d4975e6f2df7385fe0fa46ebe5681764f24eba` (`chore(workflow): establish Sprint 1 local baseline`)
  - `0ac6a8b02f811391678cd252b39c3607e2817593` (`docs(workflow): complete Sprint 1 visual and BPMN documentation`)
- **Archivos sin seguimiento al inicio de auditoría**: `docs/diagramas/EVALUACION_PROVEEDORES_visual.bpmn20.xml` (copia visual BPMN-DI pendiente de validación/aprobación en VS Code).
- **Integridad post-Sprint 1**: Confirmado que **no se alteraron reglas funcionales, código Java, BPMN ejecutables, migraciones ni dependencias** desde el cierre del Sprint 1.

---

## 1. Inventario Técnico Real (Fase A)

### 1.1 Versiones Efectivas (`pom.xml` / `application.yml`)
- **Java**: `21` (`<java.version>21</java.version>`)
- **Spring Boot**: `3.4.3` (`spring-boot-starter-parent`)
- **Flowable**: `7.2.0` (`flowable-spring-boot-starter-process`)
- **MySQL Driver**: `mysql-connector-j` (MySQL 8.0 en `local`/`dev`/`qa`/`prod`) + **H2** (`scope: test`)
- **Flyway**: `flyway-core` + `flyway-mysql` (`V1__workflow_schema.sql`, `V2__workflow_security_registry.sql`)
- **OpenAPI**: `springdoc-openapi-starter-webmvc-ui` `2.8.5`

### 1.2 Inventario de Componentes de Código
| Categoría | Cantidad | Elementos Reales |
| :--- | :---: | :--- |
| Controladores REST | `1` | `WorkflowController` (`/api/v1/workflows`, 11 endpoints) |
| Servicios y Delegados | `3` | `WorkflowEngineService`, `WorkflowEngineServiceImpl` (809 líneas), `WorkflowAutoStepDelegate` |
| Entidades JPA | `4` | `WorkflowAppRegistry`, `WorkflowInstanceLink`, `WorkflowTaskActionLog`, `WorkflowNotification` |
| Repositorios Spring Data | `4` | `WorkflowAppRegistryRepository`, `WorkflowInstanceLinkRepository`, `WorkflowTaskActionLogRepository`, `WorkflowNotificationRepository` |
| DTOs | `7` | `StartWorkflowInstanceRequest`, `CompleteWorkflowTaskRequest`, `WorkflowDefinitionDTO`, `WorkflowInstanceDTO`, `WorkflowTaskDTO`, `WorkflowHistoryItemDTO`, `WorkflowNotificationDTO` |
| Seguridad | `4` | `SecurityConfig`, `AppSecurityProperties`, `CustomJwtAuthenticationConverter`, `ServiceApiKeyAuthenticationFilter` (+ `CorrelationIdFilter`) |
| Excepciones | `5` | `GlobalExceptionHandler`, `ApiErrorResponse`, `BusinessException`, `DuplicateActionException`, `ResourceNotFoundException` |
| Migraciones Flyway | `2` | `V1__workflow_schema.sql`, `V2__workflow_security_registry.sql` |
| BPMN Ejecutables | `1` | `src/main/resources/processes/EVALUACION_PROVEEDORES.bpmn20.xml` (`37` nodos, `46` sequenceFlows, sin BPMN-DI en el ejecutable) |
| Pruebas Automatizadas | `2` | `WorkflowIntegrationTest` (2 tests), `WorkflowSecurityIntegrationTest` (5 tests) — total `7` tests |
| Documentación (`docs/`) | `6` + `11` | `README.md`, 5 manuales Markdown, 5 PNG, 5 SVG y 1 BPMN visual de revisión (`EVALUACION_PROVEEDORES_visual.bpmn20.xml`) |

---

## 2. Hallazgos Principales por Área (Fases B y C)

### 2.1 Fortalezas Comprobadas (Base Sólida Existente)
1. **Motor Flowable 7.2.0 + Flyway + MySQL/H2 operativo**: Auto-despliegue de `classpath*:/processes/*.bpmn20.xml`, `ddl-auto: validate`, `flowable.database-schema-update: true`.
2. **API REST completa para ciclo básico**: Inicio idempotente (`POST /instances`), consulta de definiciones/instancias/historial/diagrama PNG/XML, bandeja `my-tasks`, `claim`, `complete` y `notifications`.
3. **Seguridad OAuth2/JWT + S2S sólida**: Validación JWKS RS256, `CustomJwtAuthenticationConverter` (sin roles locales), `ServiceApiKeyAuthenticationFilter` con identidad fija `SYSTEM_SERVICE` (ignora headers `X-Acting-*`), bloqueo de completado de tareas humanas por `ROLE_SERVICE` y **Segregación de Funciones (SoD)** impidiendo que `requestedBy` apruebe su propia solicitud.
4. **Idempotencia base implementada**: Clave única `idempotency_key` en `workflow_instance_link` y `workflow_task_action_log`, además de `@Version` (`version_lock`).

### 2.2 Brechas, Acoplamientos a Póliza y Riesgos Detectados
1. **Acoplamiento en `applyGatewayControlVariables` (`WorkflowEngineServiceImpl.java:533-569`)**:
   - Contiene un `switch` hardcodeado con los `taskDefinitionKey` de `EVALUACION_PROVEEDORES`. Un proceso nuevo de otra aplicación (ej. `CAPITAL_HUMANO` o un proceso sintético) no recibe variables de decisión automáticas (`approved`, `lastAction`, etc.) a menos que el cliente las envíe manualmente.
2. **Acoplamiento de permisos en `@PreAuthorize` (`WorkflowController.java`)**:
   - Los endpoints mezclan permisos corporativos `WORKFLOW_*` con permisos específicos de Póliza (`POLIZA_BANDEJA_VER`, `POLIZA_BANDEJA_AUTORIZAR`, `POLIZA_EV_REQUISICION_CREAR`, `POLIZA_EV_REQUISICION_VER_DETALLE`).
3. **Aislamiento parcial en endpoints de lectura por ID (`getInstance`, `getInstanceHistory`, `getInstanceDiagram`, `getInstanceXml`, `getTaskDetail`)**:
   - Actualmente no validan que el usuario/aplicación autenticada pertenezca al `applicationCode` de la instancia consultada; si un usuario con `WORKFLOW_INSTANCIA_VER` conoce un `processInstanceId` de otra aplicación, puede leer su detalle/historial.
4. **Inconsistencia menor en `WorkflowSecurityIntegrationTest.java:84`**:
   - Lee `@Value("${rassini.workflow.security.service-api-key:}")`, pero la propiedad real en `application.yml` es `app.security.service-api-key`.
5. **Fallback de `costCenterCode` hardcodeado a `"9079"` (`WorkflowEngineServiceImpl.java:172`)**:
   - Un proceso de otra aplicación que no envíe `costCenterCode` heredaría `"9079"` (centro de costos de pruebas de Póliza) en lugar de `null`.
6. **Bug en `createNotificationsForTasks` (`WorkflowEngineServiceImpl.java:710`)**:
   - Busca `groups.stream().filter(g -> g.startsWith("ROLE_")).findFirst().orElse("ROLE_SOLICITANTE")`. Como los `candidateGroups` de IAM no llevan prefijo `ROLE_` (ej. `POLIZA_EV_AUT_JEFE_CC`), todas las notificaciones se guardan con `recipient_role = "ROLE_SOLICITANTE"`.
7. **Ausencia de proceso sintético de pruebas (`S02-06`) y cobertura insuficiente en rechazo/concurrencia/versionado**:
   - No existe un BPMN sintético independiente de Póliza para probar el motor corporativo de forma agnóstica, ni pruebas automatizadas de `REJECT` sin comentario, `RETURN`, `claim` concurrente, SoD o versionado `v1 -> v2`.
8. **BPMN ejecutable sin bloque BPMN-DI**:
   - `src/main/resources/processes/EVALUACION_PROVEEDORES.bpmn20.xml` sigue sin `<bpmndi:BPMNDiagram>` (la copia visual está en `docs/diagramas/EVALUACION_PROVEEDORES_visual.bpmn20.xml` pendiente de aprobación).

---

## 3. Validación Ejecutada en LOCAL (Fase E)

Se ejecutó `mvnw.cmd test -Dspring.profiles.active=test` (aislado con H2 en memoria, sin tocar MySQL ni ambientes DEV/QA/PROD):
- **Compilación Maven**: Exitosa.
- **Carga de Flowable 7.2.0 + Flyway `V1`/`V2` + `EVALUACION_PROVEEDORES.bpmn20.xml`**: Exitosa.
- **Pruebas ejecutadas**: `WorkflowIntegrationTest` (`2` tests) y `WorkflowSecurityIntegrationTest` (`5` tests) -> **`7/7 PASS`**.
