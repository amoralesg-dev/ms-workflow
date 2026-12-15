# Pendientes Funcionales y de Integración BPMN (Sin Decisiones Inventadas)

| ID | Flujo | Vista | Tema pendiente | Responsable de definición | Sprint destino |
| --- | --- | --- | --- | --- | --- |
| PEND-01 | `EVALUACION_PROVEEDORES` | EV-07 | Confirmar prerrequisitos exactos del conector A (ruta contrato vigente hacia RF-01). | Negocio / Compras | S04 |
| PEND-02 | `GENERACION_OC` | OC-02 | Confirmar contrato definitivo de consulta/sincronización con Graphite (`graphite_client_ms` / `ms-pagos`). | TI / Integraciones | S03-S04 |
| PEND-03 | `GENERACION_OC` | OC-03 | Confirmar razón social emisora y regla oficial de foliado de OC (referencia 040/2026). | Compras | S04 |
| PEND-04 | `CARGA_FACTURA` | CF-02/CF-03 | Confirmar política de complementos de pago y reglas fiscales complementarias a CloudCore (NEG-02). | Fiscal / Contabilidad | S05-S06 |
| PEND-05 | `REGISTRO_FACTURA` | RF-01 | Confirmar criterios exactos para otorgar y auditar `POLIZA_RF_ROL_ESPECIAL`. | Contraloría / Seguridad | S07 |
| PEND-06 | `REGISTRO_FACTURA` | RF-02 | Confirmar tolerancias de conciliación 2-Way Match (Factura vs. OC, sin recepción) y tratamiento de OC cerrada. | Compras / Contabilidad | S07 |
| PEND-07 | `REGISTRO_FACTURA` | RF-05 | Confirmar contrato final de registro QAD vía Qxtend y exportación a Portal CxP / `ms-pagos` / Integrity. | TI / ERP / Tesorería | S08 |
