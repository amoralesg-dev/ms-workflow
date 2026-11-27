# Documentación Técnica y Visual — `ms-workflow`

Bienvenido al manual técnico del microservicio corporativo **`ms-workflow`** (Spring Boot `3.4.3`, Java `21`, **Flowable `7.2.0`**, MySQL `8.0`, Flyway e IAM OAuth2/OIDC).

---

## 1. Índice de Manuales (Orden de Lectura Recomendado)

| # | Manual | Propósito |
| :-: | :--- | :--- |
| 1 | [ARQUITECTURA_WORKFLOW.md](ARQUITECTURA_WORKFLOW.md) | Arquitectura real, integración con Flowable 7.2.0, MySQL, Flyway e IAM, componentes e independencia respecto a Póliza Electrónica. |
| 2 | [GUIA_OPERACION_WORKFLOW.md](GUIA_OPERACION_WORKFLOW.md) | Arranque local (`profile: local`), variables de entorno, MySQL/Flyway, diagnóstico SQL/Actuator, logs y pruebas aisladas con H2. |
| 3 | [GUIA_INTEGRACION_API_WORKFLOW.md](GUIA_INTEGRACION_API_WORKFLOW.md) | Catálogo de los 11 endpoints REST `/api/v1/workflows`, seguridad OAuth2/JWT y S2S API Key, contratos JSON, idempotencia y errores. |
| 4 | [EJEMPLO_WORKFLOW_APROBACION.md](EJEMPLO_WORKFLOW_APROBACION.md) | Caso práctico extremo a extremo sobre el proceso real `EVALUACION_PROVEEDORES`, variables, reglas de aprobación/rechazo y comandos en LOCAL. |
| 5 | [GUIA_CREACION_FLUJOS_BPMN.md](GUIA_CREACION_FLUJOS_BPMN.md) | Tutorial paso a paso para modelar, registrar, publicar y versionar un nuevo flujo BPMN 2.0 y asignar aprobadores vía IAM. |

---

## 2. Índice de Diagramas Gráficos (`docs/diagramas/`)

Todos los diagramas están disponibles en **PNG de alta resolución (`2x`)** para vista previa inmediata en GitHub/VS Code y en **SVG vectorial** para ampliación sin pérdida:

| # | Diagrama | PNG (Alta Resolución) | SVG (Vectorial) | Manual Asociado |
| :-: | :--- | :---: | :---: | :--- |
| 1 | Arquitectura de `ms-workflow` | [arquitectura_workflow.png](diagramas/arquitectura_workflow.png) | [arquitectura_workflow.svg](diagramas/arquitectura_workflow.svg) | [ARQUITECTURA_WORKFLOW.md](ARQUITECTURA_WORKFLOW.md) |
| 2 | Flujo BPMN Real (`EVALUACION_PROVEEDORES`) | [flujo_evaluacion_proveedores.png](diagramas/flujo_evaluacion_proveedores.png) | [flujo_evaluacion_proveedores.svg](diagramas/flujo_evaluacion_proveedores.svg) | [EJEMPLO_WORKFLOW_APROBACION.md](EJEMPLO_WORKFLOW_APROBACION.md) |
| 3 | Ejemplo de Flujo Nuevo (`SOLICITUD_VACACIONES`) | [ejemplo_flujo_nuevo.png](diagramas/ejemplo_flujo_nuevo.png) | [ejemplo_flujo_nuevo.svg](diagramas/ejemplo_flujo_nuevo.svg) | [GUIA_CREACION_FLUJOS_BPMN.md](GUIA_CREACION_FLUJOS_BPMN.md) |
| 4 | Ciclo de Integración API REST | [integracion_api_workflow.png](diagramas/integracion_api_workflow.png) | [integracion_api_workflow.svg](diagramas/integracion_api_workflow.svg) | [GUIA_INTEGRACION_API_WORKFLOW.md](GUIA_INTEGRACION_API_WORKFLOW.md) |
| 5 | Operación Local y Diagnóstico | [operacion_workflow.png](diagramas/operacion_workflow.png) | [operacion_workflow.svg](diagramas/operacion_workflow.svg) | [GUIA_OPERACION_WORKFLOW.md](GUIA_OPERACION_WORKFLOW.md) |
