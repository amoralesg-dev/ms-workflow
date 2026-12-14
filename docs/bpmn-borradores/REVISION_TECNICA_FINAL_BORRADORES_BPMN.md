# Revisión Técnica Final de los Borradores BPMN (`GENERACION_OC`, `CARGA_FACTURA`, `REGISTRO_FACTURA`)

- **Fecha:** 2026-12-07
- **Alcance:** Auditoría técnica de los 3 XML en `C:\workspace\ms-workflow\docs\bpmn-borradores\` contra `WorkflowEngineServiceImpl.java` (sin modificar código, XML, IAM, migraciones ni bases de datos).
- **Impacto en cierre de Sprint 2:** **NINGUNO.** Todos los hallazgos corresponden a **Sprint 3+** (promoción de flujos verdes por el segundo desarrollador).

---

## 1. Hallazgos Bloqueantes Técnicos (impedirían ejecución en `ms-workflow` tal como están)

| ID | Proceso / Elemento | Problema Detectado | Corrección Requerida (Desarrollador 2) | Sprint |
|---|---|---|---|---|
| **BT-01** | `REGISTRO_FACTURA` / `ut_revision_comprador` | `determineAllowedActions` solo habilita `APPROVE`/`REJECT`/`RETURN` si `candidateGroups` contiene `_AUT_`/`_VOBO_` o el `id` inicia con `ut_autorizacion_`. Actualmente `ut_revision_comprador` tiene `POLIZA_EV_COMPRADOR`, por lo que el motor solo permitiría `COMPLETE` y `gw_decision_comprador` (`${lastAction == 'APPROVE'/'REJECT'/'RETURN'}`) fallaría en runtime. | Renombrar a `ut_autorizacion_revision_comprador` (o asignar permiso IAM con `_AUT_`/`_VOBO_`). | Sprint 3 |
| **BT-02** | `CARGA_FACTURA` / `rt_genera_factura_proveedor` (`receiveTask`) | `ms-workflow` no expone actualmente un endpoint `POST /instances/{id}/signal` para desbloquear un `receiveTask`. Además, el proveedor externo **no** debe autenticarse en Póliza Electrónica. | **Opción recomendada:** iniciar `CARGA_FACTURA` cuando Portal CxP / `ms-poliza-electronica` recibe el archivo cargado (documentando `Recibe OC` y `Genera Factura` como eventos externos previos a la instancia), **o** implementar un endpoint genérico de señalización S2S en Sprint 3. | Sprint 3 |
| **BT-03** | Todos los borradores / `serviceTask` con `${workflowAutoStepDelegate}` | `${workflowAutoStepDelegate}` es un **stub genérico de auditoría** (no ejecuta lógica de negocio ni calcula variables). Los gateways (`existeEnGraphite`, `complementosPagoCompletos`, `facturaValida`, `esRolEspecial`, `coincideFacturaOc`, `ocAbierta`, `excedePpto`) lanzarían `PropertyNotFoundException` si no reciben su valor previo. | Garantizar que `ms-poliza-electronica` calcule y envíe cada variable booleana explícita en `startInstance` o en el `completeTask` inmediatamente anterior al gateway (sin valores por defecto que aprueben automáticamente). | Sprint 3 |

---

## 2. Pendientes Funcionales de Negocio

| ID | Proceso / Elemento | Pendiente | Referencia | Sprint |
|---|---|---|---|---|
| **PF-01** | `REGISTRO_FACTURA` / `st_compara_factura_vs_oc` | Tolerancias exactas de 3-way match (monto, cantidad, impuestos). | `NEG-01` | Sprint 3-4 |
| **PF-02** | `CARGA_FACTURA` / `st_valida_xml_factura` | Validaciones fiscales SAT bloqueantes y regla de complementos de pago previos. | `NEG-02` | Sprint 3-4 |
| **PF-03** | `REGISTRO_FACTURA` / `gw_rol_especial_*`, `gw_excede_ppto` | Criterio exacto de `esRolEspecial`, umbrales de `excedePpto` y política de suplencia. | `NEG-03`, `FUT-01`, `FUT-04` | Sprint 3 |
| **PF-04** | `GENERACION_OC` / `ut_decision_aprobacion_proveedor` | Confirmar si la aprobación de alta de proveedor ocurre en Graphite (evento externo) o como tarea humana interna. | `FUT-02` | Sprint 3 |

---

## 3. Pendientes de Integración y Permisos IAM (Sprint Futuro)

| ID | Proceso / Elemento | Hallazgo | Acción Requerida | Sprint |
|---|---|---|---|---|
| **PI-01** | `REGISTRO_FACTURA` / `ut_vobo_direccion` | Reutiliza provisionalmente `POLIZA_EV_AUT_ESPECIAL` por conveniencia. | Definir y crear permiso IAM dedicado (ej. `POLIZA_EV_AUT_DIRECCION`) tras confirmación en `NEG-03`. | Sprint 3 |
| **PI-02** | `CARGA_FACTURA` / `ut_carga_factura` y `ut_carga_complementos` | Reutiliza provisionalmente `POLIZA_EV_REQUISICION_CREAR` (`${requestedBy}`). | Confirmar frontera con Portal CxP para que el proveedor externo cargue en Portal CxP y `ms-poliza-electronica` reciba el evento sin exponer Póliza a externos. | Sprint 3 |
| **PI-03** | `GENERACION_OC` y `REGISTRO_FACTURA` | Integraciones reales con **Graphite** (`st_verificar_existencia_graphite`, `st_sincronizar_proveedor`), **QAD** (`ut_generar_oc`, `st_registro_qad`) y **`ms-pagos`/Portal CxP** (`st_exportar_registros_pagos`) son actualmente `serviceTask` simuladas con `${workflowAutoStepDelegate}`. | Implementar adaptadores reales en `ms-poliza-electronica` (nunca dentro de `ms-workflow`). | Sprint 3-4 |

---

## 4. Mejoras Opcionales

- **MO-01 (Matriz de cobertura):** separar visualmente en columnas distintas los conteos de actividades internas, actividades externas (`start_recibe_oc`, `rt_genera_factura_proveedor`), `serviceTask` simuladas y gateways.
- **MO-02 (Ciclos de retorno):** todos los retornos (`RETURN`) en `REGISTRO_FACTURA` regresan a `ut_registro_solicitud` (`assignee="${requestedBy}"`), lo cual es alcanzable y no produce ciclos muertos; confirmar con negocio (`FUT-03`) si requiere límite máximo de devoluciones.
- **MO-03 (Independencia de instancias):** verificado que los 4 procesos (`EVALUACION_PROVEEDORES`, `GENERACION_OC`, `CARGA_FACTURA`, `REGISTRO_FACTURA`) operan como instancias Flowable independientes correlacionadas por `ms-poliza-electronica` (`businessKey` / `requisicionId` / `ocNumero` / `cfdiUuid`), sin compartir una sola instancia monolítica.
