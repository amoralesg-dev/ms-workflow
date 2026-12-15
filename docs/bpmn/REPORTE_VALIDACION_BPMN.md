# Reporte de Validación Técnica BPMN 2.0 / Flowable 7.2.0

| Archivo | Process Definition Key | Nodos | Vistas | Start/End | IDs Duplicados | Refs Inválidas | Desconectados | DI Inválido | Estado Diseño | Estado Ejecución |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| `EVALUACION_PROVEEDORES.bpmn20.xml` | `EVALUACION_PROVEEDORES` | 37 | 7 | 1/2 | 0 | 0 | 0 | 0 | **PASS** | Ejecutable (desplegado en `processes/`) |
| `GENERACION_OC.bpmn20.xml` | `GENERACION_OC` | 14 | 4 | 1/2 | 0 | 0 | 0 | 0 | **PASS** | Diseño validado (en `docs/bpmn-borradores/`, pendiente servicios de sprint) |
| `CARGA_FACTURA.bpmn20.xml` | `CARGA_FACTURA` | 11 | 4 | 1/1 | 0 | 0 | 0 | 0 | **PASS** | Diseño validado (en `docs/bpmn-borradores/`, pendiente servicios de sprint) |
| `REGISTRO_FACTURA.bpmn20.xml` | `REGISTRO_FACTURA` | 24 | 5 | 1/2 | 0 | 0 | 0 | 0 | **PASS** | Diseño validado (en `docs/bpmn-borradores/`, pendiente servicios de sprint) |

## Hallazgos resueltos
- **TEC-02 resuelto:** `GENERACION_OC` usa `POLIZA_OC_*`, `CARGA_FACTURA` usa `POLIZA_CF_GESTIONAR` y `REGISTRO_FACTURA` usa `POLIZA_RF_*` (sin reutilizar permisos de `POLIZA_EV_*`).
- **Trazabilidad UI:** los 4 XML incluyen comentarios de bloque por vista, `<documentation>` en todos los nodos, `flowable:formKey` en todas las `userTask`, y `textAnnotation` + `association` + `BPMNShape`/`BPMNEdge` en BPMN-DI.
- **Evaluación de `flowable:formKey`:** atributo nativo BPMN/Flowable 7.2.0 compatible sin alterar el contrato REST de `ms-workflow`.