# Documentación de Borradores BPMN Corregidos — Fidelidad a `Master Proveedores.pdf`

> **Estado:** **BORRADORES PRELIMINARES** en `C:\workspace\ms-workflow\docs\bpmn-borradores\`. **No** están en `src/main/resources/processes/`, **no** están desplegados, y las rutas **no** se declaran funcionalmente aprobadas ni ejecutadas en Flowable.

---

## 1. Conteo de Actividades y Gateways (Master vs Modelado)

| Proceso | Actividades Master | Actividades Modeladas | Gateways Master | Gateways Modelados | Elementos Omitidos |
|---|---:|---:|---:|---:|---|
| `GENERACION_OC` | 9 | 9 (`5 userTask`, `4 serviceTask`) | 2 | 2 | **Ninguno (0)** |
| `CARGA_FACTURA` | 8 | 8 (`1 receiveTask`, `2 userTask`, `4 serviceTask` + `start_recibe_oc`) | 2 | 2 | **Ninguno (0)** |
| `REGISTRO_FACTURA` | 11 | 11 (`7 userTask`, `4 serviceTask`) | 10 | 10 | **Ninguno (0)** |

### Separación explícita de sistemas externos
- **Graphite:** maestro y flujo de alta/aprobación de proveedores (`st_verificar_existencia_graphite`, `ut_iniciar_solicitud_alta`, `ut_decision_aprobacion_proveedor`, `st_sincronizar_proveedor`).
- **QAD (ERP):** generación/registro de Orden de Compra (`ut_generar_oc`) y registro contable de factura/póliza (`st_registro_qad`). QAD **no** sustituye a Graphite.
- **Portal CxP / `ms-pagos`:** recibe la exportación final (`st_exportar_registros_pagos`) y continúa la programación/ejecución de pago en un proceso/sistema independiente (no en la misma instancia BPMN de `REGISTRO_FACTURA`).

---

## 2. Matriz Detallada de Cobertura (9 Columnas)

### 2.1 `GENERACION_OC`
| Proceso | Actividad Original Master | ID BPMN | Tipo | Responsable / Carril | Entrada → Salida | ¿Representado? | ¿Depende de Negocio? | Justificación de Diferencias |
|---|---|---|---|---|---|---|---|---|
| `GENERACION_OC` | Recepción formato justificación | `ut_recibir_formato_justificacion` | `userTask` | Compras (`POLIZA_EV_COMPRADOR`) | `start_generacion_oc` → `st_verificar_existencia_graphite` | Sí | No | Sin diferencias |
| `GENERACION_OC` | Verificación existencia en Graphite | `st_verificar_existencia_graphite` | `serviceTask` | Sistema / Graphite | `ut_recibir_formato_justificacion` → `gw_existe_en_graphite` | Sí | Sí | Confirmar API/consulta Graphite vs `ms-pagos` |
| `GENERACION_OC` | Aviso para alta de proveedor | `st_avisar_alta_proveedor` | `serviceTask` | Sistema / Notificación | `gw_existe_en_graphite` (No) → `ut_iniciar_solicitud_alta` | Sí | No | Sin diferencias |
| `GENERACION_OC` | Inicio solicitud de alta | `ut_iniciar_solicitud_alta` | `userTask` | Compras (`POLIZA_EV_COMPRADOR`) | `st_avisar_alta_proveedor` → `ut_adjuntar_justificacion_alta` | Sí | Sí | Confirmar si se ejecuta directo en portal Graphite |
| `GENERACION_OC` | Adjuntar justificación | `ut_adjuntar_justificacion_alta` | `userTask` | Compras (`POLIZA_EV_COMPRADOR`) | `ut_iniciar_solicitud_alta` / `RETURN` → `ut_decision_aprobacion_proveedor` | Sí | No | Sin diferencias |
| `GENERACION_OC` | Decisión aprobación proveedor | `ut_decision_aprobacion_proveedor` + `gw_proveedor_aprobado` | `userTask` + `exclusiveGateway` | Contraloría / Graphite | `ut_adjuntar_justificacion_alta` → `st_sincronizar_proveedor` / `end_retorno_evaluacion_proveedores` / `RETURN` | Sí | Sí | Confirmar si es evento externo Graphite o `userTask` |
| `GENERACION_OC` | Sincronización de proveedor | `st_sincronizar_proveedor` | `serviceTask` | Integración Graphite → `ms-pagos`/QAD | `gw_proveedor_aprobado` (APPROVE) → `ut_generar_oc` | Sí | Sí | Confirmar sincronización automática existente |
| `GENERACION_OC` | Retorno a Evaluación Proveedores | `end_retorno_evaluacion_proveedores` | `endEvent` | Motor / `ms-poliza-electronica` | `gw_proveedor_aprobado` (REJECT) → fin con retorno | Sí | Sí | `ms-poliza-electronica` reabre/inicia nueva evaluación |
| `GENERACION_OC` | Generación de OC | `ut_generar_oc` | `userTask` | Compras (`POLIZA_EV_COMPRADOR`) | `gw_existe_en_graphite` (Sí) / `st_sincronizar_proveedor` → `st_notificar_oc_proveedor_solicitante` | Sí | Sí | `FUT-02`: captura manual vs emisión QAD |
| `GENERACION_OC` | Notificación a proveedor y solicitante | `st_notificar_oc_proveedor_solicitante` | `serviceTask` | Sistema | `ut_generar_oc` → `end_oc_generada` | Sí | No | Sin diferencias |

### 2.2 `CARGA_FACTURA`
| Proceso | Actividad Original Master | ID BPMN | Tipo | Responsable / Carril | Entrada → Salida | ¿Representado? | ¿Depende de Negocio? | Justificación de Diferencias |
|---|---|---|---|---|---|---|---|---|
| `CARGA_FACTURA` | Recibe OC | `start_recibe_oc` | `startEvent` | Proveedor (Externo) | Inicio → `rt_genera_factura_proveedor` | Sí | No | Evento detonador externo |
| `CARGA_FACTURA` | Genera Factura | `rt_genera_factura_proveedor` | `receiveTask` | Proveedor (Externo) | `start_recibe_oc` → `ut_carga_factura` | Sí | Sí | Actividad externa; modelada como `receiveTask` (no `userTask` interna) |
| `CARGA_FACTURA` | Carga Factura | `ut_carga_factura` | `userTask` | Proveedor / Portal | `rt_genera_factura_proveedor` / retornos → `gw_complementos_completos` | Sí | Sí | Confirmar si ocurre en Portal CxP o Póliza |
| `CARGA_FACTURA` | ¿Complementos Pago Completos? | `gw_complementos_completos` | `exclusiveGateway` | Portal (`ms-poliza`) | `ut_carga_factura` → `st_registra_factura` / `ut_carga_complementos` | Sí | Sí | Confirmar regla de validación de complementos previos |
| `CARGA_FACTURA` | Carga Complementos | `ut_carga_complementos` | `userTask` | Proveedor / Portal | `gw_complementos_completos` (No) → `ut_carga_factura` | Sí | No | Conserva retorno a Carga Factura |
| `CARGA_FACTURA` | Registra Factura | `st_registra_factura` | `serviceTask` | Portal | `gw_complementos_completos` (Sí) → `st_valida_xml_factura` | Sí | No | Sin diferencias |
| `CARGA_FACTURA` | Valida XML Factura | `st_valida_xml_factura` | `serviceTask` | Portal | `st_registra_factura` → `st_extrae_datos_xml` | Sí | Sí | `NEG-02`: reglas fiscales SAT |
| `CARGA_FACTURA` | Extrae Datos de XML | `st_extrae_datos_xml` | `serviceTask` | Portal | `st_valida_xml_factura` → `gw_factura_valida` | Sí | No | Sin diferencias |
| `CARGA_FACTURA` | ¿Factura Válida? | `gw_factura_valida` | `exclusiveGateway` | Portal | `st_extrae_datos_xml` → `st_prerregistro_solicitud` / retorno `ut_carga_factura` | Sí | Sí | `NEG-02`: causales de rechazo/corrección |
| `CARGA_FACTURA` | Prerregistro de Solicitud | `st_prerregistro_solicitud` | `serviceTask` | Portal | `gw_factura_valida` (Sí) → `end_prerregistro_completado` | Sí | No | Dispara inicio de `REGISTRO_FACTURA` |

### 2.3 `REGISTRO_FACTURA`
| Proceso | Actividad Original Master | ID BPMN | Tipo | Responsable / Carril | Entrada → Salida | ¿Representado? | ¿Depende de Negocio? | Justificación de Diferencias |
|---|---|---|---|---|---|---|---|---|
| `REGISTRO_FACTURA` | Registro de Solicitud | `ut_registro_solicitud` | `userTask` | Solicitante (`POLIZA_EV_REQUISICION_CREAR`) | `start_registro_factura` / retornos → `gw_rol_especial_inicial` | Sí | No | Sin diferencias |
| `REGISTRO_FACTURA` | Rol Especial (1ro) | `gw_rol_especial_inicial` | `exclusiveGateway` | `ms-poliza-electronica` | `ut_registro_solicitud` → `ut_vobo_contraloria` (Sí) / `st_compara_factura_vs_oc` (No) | Sí | Sí | Confirmar criterio exacto de `esRolEspecial` |
| `REGISTRO_FACTURA` | Compara Factura vs OC | `st_compara_factura_vs_oc` + `gw_coincide_factura_oc` | `serviceTask` + `exclusiveGateway` | `ms-poliza-electronica` | `gw_rol_especial_inicial` (No) → `gw_oc_abierta` / `ut_revision_comprador` | Sí | Sí | `NEG-01`: tolerancias 3-way match |
| `REGISTRO_FACTURA` | Revisión Comprador | `ut_revision_comprador` + `gw_decision_comprador` | `userTask` + `exclusiveGateway` | Compras (`POLIZA_EV_COMPRADOR`) | `gw_coincide_factura_oc` (No) → `gw_oc_abierta` / `REJECT` / `RETURN` | Sí | No | Conserva `APPROVE`/`REJECT`/`RETURN` |
| `REGISTRO_FACTURA` | OC Abierta | `gw_oc_abierta` | `exclusiveGateway` | `ms-poliza-electronica` | `gw_coincide_factura_oc` / `gw_decision_comprador` → `ut_seleccion_creacion_partida_ppto` (Sí) / `ut_aprobacion_jefe_cc` (No) | Sí | No | Sin diferencias |
| `REGISTRO_FACTURA` | Selección/creación partida presupuestada | `ut_seleccion_creacion_partida_ppto` | `userTask` | Solicitante | `gw_oc_abierta` (Sí) → `ut_aprobacion_jefe_cc` | Sí | No | Sin diferencias |
| `REGISTRO_FACTURA` | Aprobación Jefe CC | `ut_aprobacion_jefe_cc` + `gw_decision_jefe_cc` | `userTask` + `exclusiveGateway` | Jefe CC (`POLIZA_EV_AUT_JEFE_CC`) | → `gw_rol_especial_ppto` / `REJECT` / `RETURN` | Sí | Sí | `FUT-04` (suplencia) |
| `REGISTRO_FACTURA` | Rol Especial (2do) | `gw_rol_especial_ppto` | `exclusiveGateway` | `ms-poliza-electronica` | `gw_decision_jefe_cc` (APPROVE) → `ut_vobo_contraloria` (Sí) / `gw_excede_ppto` (No) | Sí | Sí | Confirmar criterio exacto de `esRolEspecial` |
| `REGISTRO_FACTURA` | Excede PPTO + Autorización Especial | `gw_excede_ppto` + `ut_autorizacion_especial` + `gw_decision_aut_especial` | `exclusiveGateway` + `userTask` | Autorización Especial (`POLIZA_EV_AUT_ESPECIAL`) | → `ut_vobo_contraloria` / `REJECT` / `RETURN` | Sí | Sí | `FUT-01` (umbrales) |
| `REGISTRO_FACTURA` | VoBo Contraloría | `ut_vobo_contraloria` + `gw_decision_contraloria` | `userTask` + `exclusiveGateway` | Contraloría (`POLIZA_EV_AUT_CONTRALORIA`) | → `ut_vobo_direccion` / `REJECT` / `RETURN` | Sí | No | Sin diferencias |
| `REGISTRO_FACTURA` | VoBo Dirección | `ut_vobo_direccion` + `gw_decision_direccion` | `userTask` + `exclusiveGateway` | Dirección (provisional `POLIZA_EV_AUT_ESPECIAL`) | → `st_cambios_estatus` / `REJECT` / `RETURN` | Sí | Sí | `NEG-03`: confirmar permiso IAM dedicado |
| `REGISTRO_FACTURA` | Cambios de estatus | `st_cambios_estatus` | `serviceTask` | `ms-poliza-electronica` | `gw_decision_direccion` (APPROVE) → `st_registro_qad` | Sí | No | Sin diferencias |
| `REGISTRO_FACTURA` | Registro QAD | `st_registro_qad` | `serviceTask` | Integración QAD | `st_cambios_estatus` → `st_exportar_registros_pagos` | Sí | Sí | Contrato integración QAD |
| `REGISTRO_FACTURA` | Exportación registros a Pagos | `st_exportar_registros_pagos` | `serviceTask` | Integración `ms-pagos` / Portal CxP | `st_registro_qad` → `end_factura_exportada_pagos` | Sí | Sí | Continuidad en Portal CxP como instancia/proceso independiente |

---

## 3. Integración Extremo a Extremo entre los 4 Procesos

| Etapa | Evento Iniciador | Condición de Cierre | Responsable de Iniciar Siguiente Instancia | Identificadores Compartidos (`businessKey` / variables) | Retornos Entre Procesos |
|---|---|---|---|---|---|
| 1. `EVALUACION_PROVEEDORES` | Creación de requisición en `ms-poliza-electronica` | `end_proceso_contrato` o `end_proceso_cotizacion` | `ms-poliza-electronica` (`WorkflowServiceClient`) | `applicationCode=POLIZA_ELECTRONICA`, `businessEntityId=requisicionId`, `businessKey=REQ-...` | N/A |
| 2. `GENERACION_OC` | Aprobación final de `EVALUACION_PROVEEDORES` | `end_oc_generada` (o `end_retorno_evaluacion_proveedores`) | `ms-poliza-electronica` | Comparte `requisicionId`, `proveedorRfc`, genera `ocNumero` | Si termina en `end_retorno_evaluacion_proveedores`, `ms-poliza-electronica` inicia nueva instancia de `EVALUACION_PROVEEDORES` vinculada a la misma requisición |
| 3. `CARGA_FACTURA` | Emisión/notificación de OC (`ocNumero`) | `end_prerregistro_completado` | `ms-poliza-electronica` (al recibir carga de XML/PDF) | Comparte `ocNumero`, `requisicionId`, agrega `cfdiUuid` y `prerregistroId` | Correcciones de complementos y XML inválido ocurren dentro de `CARGA_FACTURA` |
| 4. `REGISTRO_FACTURA` | Prerregistro completado (`prerregistroId`) | `end_factura_exportada_pagos` (o `end_registro_rechazado`) | `ms-poliza-electronica` | Comparte `ocNumero`, `cfdiUuid`, `solicitudPagoId`, genera `polizaQadId` | Retornos (`RETURN`) vuelven a `ut_registro_solicitud`; tras `st_exportar_registros_pagos`, **Portal CxP / `ms-pagos`** continúa el pago de forma independiente |
