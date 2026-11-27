# Ejemplo Práctico Completo — Flujo de Aprobación `EVALUACION_PROVEEDORES`

Este documento presenta un recorrido práctico extremo a extremo sobre el proceso real desplegado en `ms-workflow` (`src/main/resources/processes/EVALUACION_PROVEEDORES.bpmn20.xml`), ilustrando tanto la **ruta de aprobación exitosa** como el **manejo de rechazo** en ambiente **LOCAL**.

---

## 1. Caso de Uso: Evaluación de Proveedores — Ruta A (Con Contrato y Sin Exceso de Presupuesto)

En este escenario:
1. Un usuario solicitante (`solicitante1`, con permiso IAM `POLIZA_EV_REQUISICION_CREAR`) inicia una evaluación de proveedores con contrato vigente (`existeContrato = true`) y dentro del presupuesto (`excedePpto = false`).
2. El flujo ejecuta tareas automáticas (`workflowAutoStepDelegate`) y avanza hacia la cadena de aprobación:
   - **Nivel 1**: Jefe de Centro de Costos (`POLIZA_EV_AUT_JEFE_CC`).
   - **Nivel 2**: Contraloría (`POLIZA_EV_AUT_CONTRALORIA`).
3. También se muestra qué ocurre si el Jefe de CC ejecuta **`REJECT`** (el flujo retorna a `ut_selecciona_crea_partida_ppto`).

---

## 2. Diagrama BPMN del Escenario (Ruta A)

### Diagrama Completo del XML Ejecutable (`EVALUACION_PROVEEDORES.bpmn20.xml`)

![Flujo BPMN Real EVALUACION_PROVEEDORES](diagramas/flujo_evaluacion_proveedores.png)

> Versión vectorial escalable: [flujo_evaluacion_proveedores.svg](diagramas/flujo_evaluacion_proveedores.svg)
> *Nota: Este diagrama representa fielmente todos los nodos, compuertas, condiciones y retornos definidos en `src/main/resources/processes/EVALUACION_PROVEEDORES.bpmn20.xml` (Ruta A con contrato y Ruta B de cotizaciones).*

### Vista Simplificada en Mermaid (Ruta A)

```mermaid
flowchart TD
    S(("start_evaluacion_proveedores")) --> T1["ut_identifica_necesidad<br/>(Solicitante)"]
    T1 --> T2["ut_define_alcance<br/>(Solicitante)"]
    T2 --> T3["ut_crea_requisicion<br/>(Solicitante)"]
    T3 --> ST1[["st_crea_registro_cc<br/>(AutoStep)"]]
    ST1 --> GW1{"¿Existe Contrato?<br/>gw_existe_contrato"}

    GW1 -->|"existeContrato == true"| ST2[["st_extrae_info_contrato<br/>(AutoStep)"]]
    ST2 --> T4["ut_selecciona_partida_ppto_contrato<br/>(Solicitante)"]
    T4 --> T5["ut_selecciona_crea_partida_ppto<br/>(Solicitante)"]
    T5 --> GW2{"¿Excede PPTO?<br/>gw_excede_ppto_contrato"}

    GW2 -->|"excedePpto == false"| A1["ut_autorizacion_jefe_cc_contrato<br/>(POLIZA_EV_AUT_JEFE_CC)"]
    A1 --> GW3{"¿Aprobado Jefe CC?<br/>gw_decision_jefe_cc_contrato"}

    GW3 -->|"aprobadoJefeCcContrato == false<br/>(REJECT / RETURN)"| T5
    GW3 -->|"aprobadoJefeCcContrato == true<br/>(APPROVE)"| A2["ut_autorizacion_contraloria_contrato<br/>(POLIZA_EV_AUT_CONTRALORIA)"]

    A2 --> GW4{"¿Aprobado Contraloría?<br/>gw_decision_contraloria_contrato"}
    GW4 -->|"aprobadoContraloriaContrato == false<br/>(REJECT / RETURN)"| A1
    GW4 -->|"aprobadoContraloriaContrato == true<br/>(APPROVE)"| E(("end_proceso_contrato"))
```

---

## 3. Variables del Proceso y Reglas de Aprobación

### Variables Clave
| Variable | Tipo | Origen / Comportamiento |
| :--- | :---: | :--- |
| `requestedBy` | `String` | Inyectada automáticamente por `ms-workflow` desde el `sub` del JWT al iniciar la instancia. |
| `costCenterCode` | `String` | Enviada en `StartWorkflowInstanceRequest.costCenterCode` (fallback `"9079"`). |
| `existeContrato` | `Boolean` | Evaluada en `gw_existe_contrato` tras `ut_crea_requisicion` (por defecto `false` si no se envía). |
| `excedePpto` | `Boolean` | Evaluada en `gw_excede_ppto_contrato` tras `ut_selecciona_crea_partida_ppto` (por defecto `false`). |
| `aprobadoJefeCcContrato` | `Boolean` | Asignada automáticamente por `applyGatewayControlVariables`: `true` si `action=APPROVE`, `false` si `REJECT`/`RETURN`. |
| `aprobadoContraloriaContrato` | `Boolean` | Asignada automáticamente por `applyGatewayControlVariables`: `true` si `action=APPROVE`, `false` si `REJECT`/`RETURN`. |

### Reglas de Seguridad y Negocio Aplicadas por el Motor
1. **Permisos IAM**:
   - Solicitante requiere `POLIZA_EV_REQUISICION_CREAR` (y `WORKFLOW_TAREA_COMPLETAR` o `POLIZA_BANDEJA_AUTORIZAR` para `/complete`).
   - Jefe de CC requiere `POLIZA_EV_AUT_JEFE_CC` + `POLIZA_BANDEJA_AUTORIZAR` (o `WORKFLOW_TAREA_COMPLETAR`).
   - Contraloría requiere `POLIZA_EV_AUT_CONTRALORIA` + `POLIZA_BANDEJA_AUTORIZAR` (o `WORKFLOW_TAREA_COMPLETAR`).
2. **Segregación de funciones (SoD)**: Si `solicitante1` intenta aprobar `ut_autorizacion_jefe_cc_contrato` de su propia instancia, el motor responde `403 Forbidden`.
3. **Comentario obligatorio en rechazo**: Si el aprobador envía `"action": "REJECT"` sin `comment`, el motor responde `400 Bad Request`.

---

## 4. Ejecución Paso a Paso en LOCAL (Ejemplos API)

> **Prerrequisitos**: Tener `ms-workflow` corriendo en `http://localhost:8085`, MySQL local activo y tokens JWT válidos emitidos por el IAM local (`TOKEN_SOLICITANTE`, `TOKEN_JEFE_CC`, `TOKEN_CONTRALORIA`).

### Paso 1: Iniciar la instancia (`POST /api/v1/workflows/instances`)
```powershell
$body = @{
  applicationCode      = "POLIZA_ELECTRONICA"
  processDefinitionKey = "EVALUACION_PROVEEDORES"
  businessKey          = "REQ-DEMO-001"
  businessEntityType   = "REQUISICION_EVALUACION"
  businessEntityId     = "9001"
  costCenterCode       = "9079"
  variables            = @{ existeContrato = $true; excedePpto = $false }
} | ConvertTo-Json -Depth 4

$inst = Invoke-RestMethod -Method Post `
  -Uri "http://localhost:8085/api/v1/workflows/instances" `
  -Headers @{ Authorization = "Bearer $TOKEN_SOLICITANTE" } `
  -ContentType "application/json" -Body $body

$procId = $inst.processInstanceId
$taskId = $inst.activeTasks[0].taskId
```
**Resultado esperado**: `status = "ACTIVE"`, `currentActivityId = "ut_identifica_necesidad"`.

### Paso 2: Completar tareas del solicitante (`COMPLETE`)
Se ejecuta `POST /api/v1/workflows/tasks/{taskId}/complete` con `TOKEN_SOLICITANTE` sucesivamente para:
1. `ut_identifica_necesidad` -> avanza a `ut_define_alcance`
2. `ut_define_alcance` -> avanza a `ut_crea_requisicion`
3. `ut_crea_requisicion` (con `existeContrato = true`) -> ejecuta automáticamente `st_crea_registro_cc` y `st_extrae_info_contrato`, y avanza a `ut_selecciona_partida_ppto_contrato`
4. `ut_selecciona_partida_ppto_contrato` -> avanza a `ut_selecciona_crea_partida_ppto`
5. `ut_selecciona_crea_partida_ppto` (con `excedePpto = false`) -> avanza a **`ut_autorizacion_jefe_cc_contrato`**

```powershell
$completeBody = @{ action = "COMPLETE"; comment = "Paso completado en prueba local" } | ConvertTo-Json
$inst = Invoke-RestMethod -Method Post `
  -Uri "http://localhost:8085/api/v1/workflows/tasks/$taskId/complete" `
  -Headers @{ Authorization = "Bearer $TOKEN_SOLICITANTE" } `
  -ContentType "application/json" -Body $completeBody
```

### Paso 3: Consultar bandeja y aprobar como Jefe de CC (`APPROVE`)
```powershell
# Consultar bandeja del Jefe de CC
$tasks = Invoke-RestMethod -Uri "http://localhost:8085/api/v1/workflows/tasks/my-tasks?applicationCode=POLIZA_ELECTRONICA&costCenterCode=9079" `
  -Headers @{ Authorization = "Bearer $TOKEN_JEFE_CC" }
$jefeTaskId = ($tasks | Where-Object { $_.processInstanceId -eq $procId }).taskId

# Aprobar (si se enviara action="REJECT" con comment, el flujo regresaria a ut_selecciona_crea_partida_ppto)
$approveBody = @{ action = "APPROVE"; comment = "Aprobado por Jefe de Centro de Costos" } | ConvertTo-Json
$inst = Invoke-RestMethod -Method Post `
  -Uri "http://localhost:8085/api/v1/workflows/tasks/$jefeTaskId/complete" `
  -Headers @{ Authorization = "Bearer $TOKEN_JEFE_CC" } `
  -ContentType "application/json" -Body $approveBody
```
**Resultado esperado**: `currentActivityId = "ut_autorizacion_contraloria_contrato"`.

### Paso 4: Aprobar como Contraloría (`APPROVE`) y finalizar
```powershell
$contraloriaTaskId = $inst.activeTasks[0].taskId
$approveContraloria = @{ action = "APPROVE"; comment = "Aprobado por Contraloria" } | ConvertTo-Json
$finalInst = Invoke-RestMethod -Method Post `
  -Uri "http://localhost:8085/api/v1/workflows/tasks/$contraloriaTaskId/complete" `
  -Headers @{ Authorization = "Bearer $TOKEN_CONTRALORIA" } `
  -ContentType "application/json" -Body $approveContraloria
```
**Resultado esperado**:
- `status`: `"COMPLETED"`
- `currentActivityName`: `"Finalizado"`
- `activeTasks`: `[]`
- `completedAt`: timestamp de finalización.

### Paso 5: Verificar historial y diagrama
```powershell
# Historial completo (incluye serviceTasks como AUTO_EXECUTED y comentarios de aprobadores)
Invoke-RestMethod -Uri "http://localhost:8085/api/v1/workflows/instances/$procId/history" `
  -Headers @{ Authorization = "Bearer $TOKEN_SOLICITANTE" }

# Descargar diagrama PNG
Invoke-WebRequest -Uri "http://localhost:8085/api/v1/workflows/instances/$procId/diagram" `
  -Headers @{ Authorization = "Bearer $TOKEN_SOLICITANTE" } `
  -OutFile "diagrama-$procId.png"
```
