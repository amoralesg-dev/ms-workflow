# Sprint 2 — Plan de Remediación e Implementación (`ms-workflow`)

Este plan define el orden recomendado de ejecución para cerrar las brechas identificadas en la auditoría inicial (`33 h` restantes) sin romper compatibilidad con `EVALUACION_PROVEEDORES` ni acoplar `ms-workflow` a Póliza Electrónica.

---

## 1. Orden Recomendado de Implementación

```mermaid
flowchart LR
    P1["Paso 1: S02-04<br/>Aislamiento y Seguridad (6 h)"] --> P2["Paso 2: S02-02 + S02-03<br/>Generalización Motor y API (13 h)"]
    P2 --> P3["Paso 3: S02-05<br/>Concurrencia e Idempotencia (5 h)"]
    P3 --> P4["Paso 4: S02-01<br/>Hardening MySQL/Config (3 h)"]
    P4 --> P5["Paso 5: S02-06<br/>Proceso Sintético y Suite Tests (6 h)"]
```

---

## 2. Cambios Previstos por Archivo (Sujeto a Autorización)

### Paso 1 — Seguridad y Aislamiento Multi-Aplicación (`S02-04`, `6 h`)
- **`WorkflowController.java` y `WorkflowEngineServiceImpl.java`**:
  - Validar que el usuario autenticado (o servicio S2S) tenga permiso acorde al `permission_prefix` registrado en `workflow_app_registry` para el `applicationCode` de la instancia/tarea consultada en `getInstance`, `getInstanceHistory`, `getInstanceDiagram`, `getInstanceXml` y `getTaskDetail`.
  - Mantener compatibilidad temporal con permisos `POLIZA_*` mientras se estandariza `WORKFLOW_*` en IAM.
- **`WorkflowSecurityIntegrationTest.java`**:
  - Corregir `@Value("${app.security.service-api-key:}")` (actualmente apunta a `rassini.workflow.security.service-api-key`).

### Paso 2 — Generalización del Motor BPMN y API de Tareas (`S02-02` + `S02-03`, `13 h`)
- **`WorkflowEngineServiceImpl.java`**:
  - **Generalizar `applyGatewayControlVariables`**: Inyectar siempre variables estándar agnósticas al proceso (`approved: boolean`, `lastAction: String`, `lastTaskKey: String`, `lastPerformedBy: String`), manteniendo el `switch` de `EVALUACION_PROVEEDORES` como adaptador de compatibilidad hacia atrás sin requerir nuevos `case` para futuros procesos.
  - **Corregir `createNotificationsForTasks`**: Guardar el `candidateGroup` real de IAM (normalizado) en `recipient_role` en lugar de caer al fallback `"ROLE_SOLICITANTE"`.
  - **Eliminar fallback `"9079"`**: Permitir `costCenterCode = null` cuando la aplicación consumidora no utilice centros de costos.
  - **Exponer resumen/contador de tareas pendientes**: Agregar `GET /api/v1/workflows/tasks/my-tasks/summary` (conteo por `applicationCode`) para alimentar el Portal de Empleados.
- **`EVALUACION_PROVEEDORES.bpmn20.xml`** *(solo tras aprobación visual del usuario)*:
  - Integrar el bloque `<bpmndi:BPMNDiagram>` validado en `docs/diagramas/EVALUACION_PROVEEDORES_visual.bpmn20.xml` sin alterar ningún elemento ejecutable.

### Paso 3 — Idempotencia y Concurrencia (`S02-05`, `5 h`)
- **`GlobalExceptionHandler.java`**:
  - Agregar manejador para `DataIntegrityViolationException` devolviendo `409 Conflict` (`ApiErrorResponse`) en lugar de `500 Internal Server Error`.
- **`WorkflowEngineServiceImpl.java`**:
  - En `startInstance`, capturar colisión concurrente de `idempotency_key` para retornar la instancia ya creada de forma idempotente.
  - En `completeTask`, garantizar que un doble envío concurrente retorne `409 Conflict` limpio sin alterar el estado de Flowable.

### Paso 4 — Hardening Flowable + MySQL (`S02-01`, `3 h`)
- **`application-local.yml` / pruebas de arranque MySQL**:
  - Verificar arranque limpio sobre esquema MySQL 8.0 vacío en LOCAL (`V1`, `V2`, tablas `ACT_*`).
  - Documentar política de `flowable.async-executor-activate` (mantener `false` en Sprint 2; habilitar solo cuando existan `timerEvent` o jobs asíncronos).

### Paso 5 — Proceso Sintético y Suite de Pruebas (`S02-06`, `6 h`)
- **`src/test/resources/processes/PROCESO_SINTETICO_TEST.bpmn20.xml`** *(exclusivo de tests)*:
  - Proceso mínimo genérico (solicitud -> aprobación -> compuerta `${approved == true}` -> fin / retorno a corrección) registrado bajo una aplicación de prueba (`CAPITAL_HUMANO`).
- **`WorkflowSyntheticIntegrationTest.java`** *(nuevo)*:
  - Probar ciclo completo agnóstico a Póliza: `start`, `my-tasks`, `claim`, `claim` duplicado (`409`), `REJECT` sin comentario (`400`), `REJECT` con comentario y retorno, `APPROVE`, segregación de funciones (`403`), idempotencia (`409`), aislamiento entre `POLIZA_ELECTRONICA` y `CAPITAL_HUMANO` (`403`), e historial + diagrama PNG.

---

## 3. Riesgos y Mitigaciones

| Riesgo | Impacto | Mitigación |
| :--- | :---: | :--- |
| Romper compatibilidad con `ms-poliza-electronica` al generalizar variables | Alto | Conservar las variables actuales de `EVALUACION_PROVEEDORES` junto a las nuevas variables genéricas (`approved`, `lastAction`). |
| Falsos rechazos `403` al endurecer aislamiento en `GET /instances/{id}` | Medio | Permitir lectura a `WORKFLOW_SERVICE_INTERNAL`, al `requestedBy`, y a usuarios con permiso del prefijo de la aplicación (`workflow_app_registry.permission_prefix`). |
| Colisiones en pruebas H2 por nombres de `idempotencyKey` | Bajo | Usar `businessEntityId` únicos por método de prueba y `@Transactional` o limpieza controlada. |
