# Variables de Proceso BPMN — Póliza Electrónica

| Variable | Flujo(s) | Tipo | Productor | Consumidor / Gateway |
| --- | --- | --- | --- | --- |
| `applicationCode` | Todos | String (`POLIZA_ELECTRONICA`) | Inicio desde UI / `ms-poliza-electronica` | Registro y autorización `ms-workflow` |
| `costCenterCode` | EV, RF | String | Inicio desde UI | Filtrado de bandeja y notificaciones |
| `nominalApprover` | Todos (S02-10) | String (username IAM) | `ms-poliza-electronica` | `NominalApproverResolver` (suplencias) |
| `lastAction` | Todos | String (`COMPLETE`/`APPROVE`/`REJECT`/`RETURN`) | `WorkflowEngineServiceImpl.completeTask` | Compuertas de decisión de autorizadores |
| `existeContrato` | EV | Boolean | `ut_crea_requisicion` (EV-02) | `gw_existe_contrato` |
| `cantidadCotizaciones` | EV | Integer | `ut_carga_cotizaciones` (EV-03) | `gw_existen_3_cotizaciones` |
| `excedePresupuesto` | EV, RF | Boolean | `ut_selecciona_partida_*` (EV-05 / RF-03) | `gw_excede_ppto_contrato`, `gw_excede_no_existe_ppto`, `gw_excede_ppto` |
| `existeEnGraphite` | OC | Boolean | `st_verificar_existencia_graphite` (OC-02) | `gw_existe_en_graphite` |
| `complementosCompletos` | CF | Boolean | `ut_carga_factura` (CF-02) | `gw_complementos_completos` |
| `facturaValida` | CF | Boolean | `st_valida_xml_factura` (CF-03) | `gw_factura_valida` |
| `rolEspecial` | RF | Boolean | `ut_registro_solicitud` (RF-01) | `gw_rol_especial_inicial`, `gw_rol_especial_ppto` |
| `coincideFacturaOc` | RF | Boolean | `st_compara_factura_vs_oc` (RF-02, 2-Way Match) | `gw_coincide_factura_oc` |
| `ocAbierta` | RF | Boolean | `st_compara_factura_vs_oc` (RF-02) | `gw_oc_abierta` |
