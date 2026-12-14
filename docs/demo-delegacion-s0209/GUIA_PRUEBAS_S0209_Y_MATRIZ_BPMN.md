# Guía de Pruebas Funcionales S02-09 y Matriz de Tareas Delegables en Póliza Electrónica

> **Nota de estado:** Las pruebas funcionales manuales en Postman quedan **PENDIENTES DE EJECUCIÓN Y EVIDENCIA** en LOCAL. Las pruebas automatizadas de integración en `ms-workflow` (`45/45 PASS`) ya validan el comportamiento del motor.

---

## 1. Preparación en LOCAL
1. Importar en Postman Desktop:
   - Entorno: `docs/demo-delegacion-s0209/postman/DEMO_DELEGACION_LOCAL.postman_environment.json`
   - Colección: `docs/demo-delegacion-s0209/postman/DEMO_DELEGACION_S0209.postman_collection.json`
2. Obtener tokens JWT **RS256** mediante OAuth2 Authorization Code + PKCE (`rassini-postman-test-client`) en `{{iam_base_url}}` y asignarlos en el entorno (sin secretos en el repositorio):
   - `solicitante_token` (`s2_solicitante`)
   - `titular_token` (`s2_autorizador_cc`)
   - `delegado_token` (segundo usuario con `POLIZA_EV_AUT_JEFE_CC` + `WORKFLOW_TAREA_COMPLETAR`)
   - `admin_token` (usuario con `WORKFLOW_ADMIN`)
   - `sin_permiso_token` (`s2_comprador`, sin `POLIZA_EV_AUT_JEFE_CC`)
3. `demo_process_key` apunta por defecto a `DEMO_SOLICITUD_DOS_PASOS` (ya desplegado y registrado en `V5`); si se desea probar el XML sintético `DEMO_DELEGACION_APROBACIONES.bpmn20.xml`, copiarlo temporalmente a `processes/` solo en LOCAL.

---

## 2. Tabla de Resultados Esperados (13 Escenarios)

| # | Escenario | Endpoint | Token | Resultado Esperado |
|---|---|---|---|---|
| 1 | Iniciar instancia DEMO | `POST /api/v1/workflows/instances` | `solicitante_token` | `201 Created`, guarda `demo_instance_id` y `demo_task_id` |
| 2 | Completar captura → avanzar a aprobación | `POST /tasks/{{demo_task_id}}/complete` (`COMPLETE`) | `solicitante_token` | `200 OK`, tarea activa de aprobación guardada en `demo_task_id` |
| 3 | Consultar titular/detalle de tarea | `GET /tasks/{{demo_task_id}}` | `titular_token` | `200 OK`, `candidateGroups` contiene `POLIZA_EV_AUT_JEFE_CC` |
| 4 | Delegar aprobación a suplente | `POST /tasks/{{demo_task_id}}/delegate` | `titular_token` | `200 OK`, `status = ACTIVE`, `delegationType = DELEGATION` |
| 5 | Consultar delegación y vigencia | `GET /tasks/{{demo_task_id}}/delegations` | `titular_token` | `200 OK`, lista delegación activa con `expiresAt` |
| 6 | Aprobar con identidad del delegado | `POST /tasks/{{demo_task_id}}/complete` (`APPROVE`) | `delegado_token` | `200 OK`, `status = COMPLETED` |
| 7 | Verificar resultado del proceso | `GET /instances/{{demo_instance_id}}` | `titular_token` | `200 OK`, `status = COMPLETED` |
| 8 | Auditar titular y aprobador efectivo | `GET /instances/{{demo_instance_id}}/history` + `/delegations` | `titular_token` | `200 OK`, `performedBy = delegado` y `originalOwner = titular` |
| 9 | 2da instancia: delegar y revocar | `POST /tasks/{{demo_task_id}}/delegation/revoke` | `titular_token` | `200 OK`, `status = REVOKED` |
| 10 | Titular recupera posibilidad de actuar | `POST /tasks/{{demo_task_id}}/complete` (`APPROVE`) | `titular_token` | `200 OK`, `COMPLETED` (delegado bloqueado con `403`) |
| 11 | Expiración de delegación temporal | `POST /tasks/{{demo_task_id}}/complete` tras `expiresAt` | `delegado_token` | `403 Forbidden`, delegación pasa a `EXPIRED` y restaura titular |
| 12 | Reasignación administrativa | `POST /tasks/{{demo_task_id}}/reassign` | `admin_token` | `200 OK`, `delegationType = REASSIGNMENT` |
| 13 | Seguridad: usuario sin permiso intenta aprobar | `POST /tasks/{{demo_task_id}}/complete` (`APPROVE`) | `sin_permiso_token` | `403 Forbidden` |

---

## 3. Matriz de Tareas Delegables en los 4 BPMN de Póliza Electrónica (Sin Modificar los BPMN)

| Proceso BPMN | Estado BPMN | Tareas Humanas Delegables | `candidateGroups` IAM | Restricciones | Acciones | Efecto en el Proceso |
|---|---|---|---|---|---|---|
| `EVALUACION_PROVEEDORES` | **Probado (Desplegado)** | `ut_autorizacion_especial_*`, `ut_autorizacion_jefe_cc_*`, `ut_autorizacion_contraloria_*` | `POLIZA_EV_AUT_ESPECIAL`, `POLIZA_EV_AUT_JEFE_CC`, `POLIZA_EV_AUT_CONTRALORIA` | SoD (`delegado != requestedBy`), aislamiento `POLIZA_ELECTRONICA` | `APPROVE`, `REJECT`, `RETURN` | Continúa ruta normal sin alterar gateways |
| `GENERACION_OC` | **Borrador** | `ut_decision_aprobacion_proveedor` *(si se confirma como `userTask`)* | `POLIZA_EV_AUT_CONTRALORIA` *(provisional)* | SoD + confirmación Graphite vs tarea humana | `APPROVE`, `REJECT`, `RETURN` | Sincroniza proveedor o retorna a Evaluación |
| `CARGA_FACTURA` | **Borrador** | Ninguna tarea de aprobación interna *(carga es operativa/externa)* | `POLIZA_EV_REQUISICION_CREAR` *(provisional)* | Proveedor externo no entra a Póliza | `COMPLETE` | Solo delegación operativa si aplica internamente |
| `REGISTRO_FACTURA` | **Borrador** | `ut_revision_comprador` *(tras corregir `BT-01`)*, `ut_aprobacion_jefe_cc`, `ut_autorizacion_especial`, `ut_vobo_contraloria`, `ut_vobo_direccion` | `POLIZA_EV_COMPRADOR`*(BT-01)*, `POLIZA_EV_AUT_JEFE_CC`, `POLIZA_EV_AUT_ESPECIAL`, `POLIZA_EV_AUT_CONTRALORIA` | SoD + permiso dedicado Dirección (`PI-01`) | `APPROVE`, `REJECT`, `RETURN` | Avanza hacia Registro QAD / Exportación Pagos |

---

## 4. Brechas Técnicas Pendientes para Integrar con los BPMN Reales
1. **Validación en línea de usuario delegado contra IAM:** conectar `DelegateIdentityValidationService` con un cliente HTTP S2S hacia `employee-portal` para consultar automáticamente si el delegado existe, está habilitado y sus autoridades efectivas (sin depender de que el cliente envíe `delegateAuthorities`).
2. **Restricciones por empresa / centro de costos:** incorporar filtro opcional de centro de costos en `DelegateIdentityValidationService` cuando IAM/Póliza exponga el catálogo de responsables por CC (`SOL-02`).
3. **Corrección `BT-01` y `PI-01` en `REGISTRO_FACTURA`:** renombrar `ut_revision_comprador` a `ut_autorizacion_revision_comprador` y definir permiso IAM dedicado para `ut_vobo_direccion` antes de promover el borrador.
