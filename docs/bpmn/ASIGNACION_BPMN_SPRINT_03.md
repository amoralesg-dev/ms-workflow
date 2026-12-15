# Asignación BPMN — Sprint 03 (D1 vs D2)

## Desarrollador 1 (D1) — `EVALUACION_PROVEEDORES` (Vistas EV-01 a EV-05)

| Vista | Task Definition Key | Actividad | Tipo | Permiso IAM |
| --- | --- | --- | --- | --- |
| EV-01 | `start_evaluacion_proveedores` | Inicio Evaluación de Proveedores | startEvent | `N/A (Sistema / Evento)` |
| EV-02 | `ut_identifica_necesidad` | Identifica Necesidad | userTask | `POLIZA_EV_REQUISICION_CREAR` |
| EV-02 | `ut_define_alcance` | Define Alcance | userTask | `POLIZA_EV_REQUISICION_CREAR` |
| EV-02 | `ut_crea_requisicion` | Crea Requisición | userTask | `POLIZA_EV_REQUISICION_CREAR` |
| EV-02 | `st_crea_registro_cc` | Crea Registro en CC asignado a Usuario | serviceTask | `N/A (Sistema / Evento)` |
| EV-02 | `gw_existe_contrato` | ¿Existe Contrato? | exclusiveGateway | `N/A (Sistema / Evento)` |
| EV-02 | `st_extrae_info_contrato` | Extrae información de Contrato | serviceTask | `N/A (Sistema / Evento)` |
| EV-05 | `ut_selecciona_partida_ppto_contrato` | Selecciona Partida de PPTO | userTask | `POLIZA_EV_REQUISICION_CREAR` |
| EV-05 | `ut_selecciona_crea_partida_ppto` | Selecciona o Crea Partida de PPTO | userTask | `POLIZA_EV_REQUISICION_CREAR` |
| EV-05 | `gw_excede_ppto_contrato` | ¿Excede PPTO? | exclusiveGateway | `N/A (Sistema / Evento)` |
| EV-03 | `ut_identifica_proveedores` | Identifica Proveedores Potenciales | userTask | `POLIZA_EV_REQUISICION_CREAR` |
| EV-03 | `ut_solicita_cotizaciones` | Solicita Cotizaciones | userTask | `POLIZA_EV_REQUISICION_CREAR` |
| EV-03 | `ut_carga_cotizaciones` | Carga Cotizaciones | userTask | `POLIZA_EV_REQUISICION_CREAR` |
| EV-03 | `gw_existen_3_cotizaciones` | ¿Existen 3 cotizaciones? | exclusiveGateway | `N/A (Sistema / Evento)` |
| EV-03 | `ut_genera_justificacion_excepcion` | Genera Justificación Excepción | userTask | `POLIZA_EV_REQUISICION_CREAR` |
| EV-03 | `st_extrae_info_cotizacion` | Extrae información de Cotización | serviceTask | `N/A (Sistema / Evento)` |
| EV-04 | `ut_completa_datos_evaluacion` | Completa Datos (Evaluación Técnica) | userTask | `POLIZA_EV_REQUISICION_CREAR` |
| EV-04 | `st_genera_matriz_comparativa` | Genera Matriz Comparativa | serviceTask | `N/A (Sistema / Evento)` |
| EV-05 | `ut_selecciona_partida_ppto_cotizacion` | Selecciona Partida de PPTO (Cotizaciones) | userTask | `POLIZA_EV_REQUISICION_CREAR` |
| EV-05 | `gw_excede_no_existe_ppto` | ¿Excede o NO existe PPTO? | exclusiveGateway | `N/A (Sistema / Evento)` |

## Desarrollador 2 (D2) — `GENERACION_OC` (Vistas OC-01 y OC-02)

| Vista | Task Definition Key | Actividad | Tipo | Permiso IAM |
| --- | --- | --- | --- | --- |
| OC-01 | `start_generacion_oc` | Inicio Generación OC | startEvent | `N/A (Sistema / Evento)` |
| OC-01 | `ut_recibir_formato_justificacion` | Recibir Formato de Justificación | userTask | `POLIZA_OC_RECIBIR_JUSTIFICACION` |
| OC-02 | `st_verificar_existencia_graphite` | Verificar Existencia en Graphite | serviceTask | `N/A (Sistema / Evento)` |
| OC-02 | `gw_existe_en_graphite` | ¿Existe Proveedor en Graphite? | exclusiveGateway | `N/A (Sistema / Evento)` |
| OC-02 | `st_avisar_alta_proveedor` | Aviso para Alta de Proveedor | serviceTask | `N/A (Sistema / Evento)` |
| OC-02 | `ut_iniciar_solicitud_alta` | Iniciar Solicitud de Alta de Proveedor | userTask | `POLIZA_OC_ALTA_PROVEEDOR_SOLICITAR` |
| OC-02 | `ut_adjuntar_justificacion_alta` | Adjuntar Justificación | userTask | `POLIZA_OC_ALTA_PROVEEDOR_SOLICITAR` |
| OC-02 | `ut_decision_aprobacion_proveedor` | Decisión de Aprobación de Proveedor (Graphite) | userTask | `POLIZA_OC_ALTA_PROVEEDOR_SOLICITAR` |
| OC-02 | `gw_proveedor_aprobado` | ¿Proveedor Aprobado? | exclusiveGateway | `N/A (Sistema / Evento)` |