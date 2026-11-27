# Arquitectura Técnica — `ms-workflow`

## 1. Propósito y Alcance

`ms-workflow` es el microservicio corporativo de administración y ejecución de flujos de trabajo **BPMN 2.0** basado en **Flowable 7.2.0** y **Spring Boot 3.4.3 (Java 21)**.

Su responsabilidad es proveer un motor centralizado, auditable e idempotente para:
- Desplegar y versionar definiciones de procesos BPMN 2.0.
- Iniciar y correlacionar instancias de proceso vinculadas a entidades de negocio externas.
- Gestionar bandejas de tareas humanas, reclamación (`claim`), ejecución de acciones (`COMPLETE`, `APPROVE`, `REJECT`, `RETURN`) y segregación de funciones.
- Conservar trazabilidad histórica, diagramas PNG/XML de estado en vivo y notificaciones de tareas pendientes.

---

## 2. Stack Tecnológico Real

| Capa | Tecnología / Versión | Referencia en el Proyecto |
| :--- | :--- | :--- |
| Lenguaje y Runtime | Java 21 | `pom.xml` (`<java.version>21</java.version>`) |
| Framework | Spring Boot `3.4.3` | `pom.xml` |
| Motor BPMN 2.0 | Flowable `7.2.0` (`flowable-spring-boot-starter-process`) | `pom.xml` |
| Persistencia ORM | Spring Data JPA / Hibernate (`ddl-auto: validate`) | `application.yml` |
| Base de Datos | MySQL 8.0 (`rassini_workflow_db`) | `application-local.yml` |
| Migraciones SQL | Flyway (`flyway-core`, `flyway-mysql`) | `src/main/resources/db/migration/` |
| Seguridad | Spring Security + OAuth2 Resource Server (JWT/JWKS) + API Key S2S | `SecurityConfig.java` |
| Documentación API | Springdoc OpenAPI `2.8.5` (`/swagger-ui.html`, `/v3/api-docs`) | `OpenApiConfig.java` |
| Observabilidad | Spring Boot Actuator (`/actuator/health`, `/info`, `/prometheus`) | `application.yml` |
| Pruebas | JUnit 5, Mockito, Spring Security Test, H2 (perfil `test`) | `pom.xml` |

---

## 3. Diagrama de Arquitectura

![Arquitectura de ms-workflow](diagramas/arquitectura_workflow.png)

> Versión vectorial escalable: [arquitectura_workflow.svg](diagramas/arquitectura_workflow.svg)

```mermaid
flowchart LR
    subgraph Consumidores["Aplicaciones Consumidoras"]
        POL_UI["Frontend / Portal<br/>(Angular + OIDC PKCE)"]
        POL_BE["Microservicios de Negocio<br/>(ej. ms-poliza-electronica)"]
    end

    subgraph IAM["IAM Corporativo (employee-portal)"]
        JWKS["/oauth2/jwks<br/>Emisor OIDC / JWT"]
    end

    subgraph MSWF["ms-workflow (Puerto 8085)"]
        FILT["CorrelationIdFilter +<br/>ServiceApiKeyAuthenticationFilter +<br/>OAuth2 JWT Resource Server"]
        CTRL["WorkflowController<br/>/api/v1/workflows/**"]
        SVC["WorkflowEngineServiceImpl"]
        DEL["WorkflowAutoStepDelegate<br/>(JavaDelegate)"]
        FLOW["Flowable 7.2.0 Engine<br/>Repository / Runtime / Task / History"]
    end

    subgraph DB["MySQL 8.0 (rassini_workflow_db)"]
        T_CORP["Tablas Corporativas (Flyway)<br/>workflow_app_registry<br/>workflow_instance_link<br/>workflow_task_action_log<br/>workflow_notification"]
        T_FLOW["Tablas Flowable (ACT_*)<br/>ACT_RE_* / ACT_RU_* / ACT_HI_*"]
    end

    POL_UI -->|"Bearer JWT (Usuario)"| FILT
    POL_BE -->|"Bearer JWT (S2S) o<br/>X-Service-Api-Key"| FILT
    FILT -->|"Valida firma RSA"| JWKS
    FILT --> CTRL --> SVC
    SVC --> FLOW
    FLOW --> DEL
    SVC --> T_CORP
    FLOW --> T_FLOW
```

---

## 4. Integraciones Principales

### 4.1 Integración con Flowable 7.2.0
`ms-workflow` embebe el motor Flowable mediante `flowable-spring-boot-starter-process` (`7.2.0`) configurado en `src/main/resources/application.yml`:
- `flowable.database-schema-update: true`: Flowable crea y actualiza automáticamente sus tablas internas (`ACT_RE_*`, `ACT_RU_*`, `ACT_HI_*`, `ACT_GE_*`) en el mismo esquema MySQL (`rassini_workflow_db`).
- `flowable.check-process-definitions: true` y `flowable.process-definition-location-prefix: classpath*:/processes/`: Al iniciar el servicio, Flowable escanea y despliega automáticamente cualquier archivo `*.bpmn20.xml` ubicado en `src/main/resources/processes/`.
- `flowable.async-executor-activate: false`: El ejecutor asíncrono de trabajos/temporizadores está deshabilitado actualmente.
- Servicios de Flowable inyectados en `WorkflowEngineServiceImpl`:
  - `RepositoryService`: Consulta de definiciones BPMN, modelos `BpmnModel` y XML de despliegue.
  - `RuntimeService`: Arranque de instancias (`startProcessInstanceByKey`), lectura de variables y actividades activas.
  - `TaskService`: Consulta de tareas activas, `identityLinks` (`candidateGroups`), `claim`, comentarios y `complete`.
  - `HistoryService`: Consulta de `HistoricProcessInstance`, `HistoricActivityInstance` y `HistoricVariableInstance`.
  - `DefaultProcessDiagramGenerator`: Generación en memoria del diagrama PNG resaltando las actividades activas.

### 4.2 Integración con MySQL y Flyway
- **Flyway** gestiona exclusivamente las 4 tablas corporativas de correlación, seguridad y auditoría (`ddl-auto: validate` en Hibernate):
  - `V1__workflow_schema.sql`: Crea `workflow_app_registry`, `workflow_instance_link`, `workflow_task_action_log`, `workflow_notification` y la semilla inicial de aplicaciones (`POLIZA_ELECTRONICA`, `CAPITAL_HUMANO`, `PRESUPUESTOS_CORP`).
  - `V2__workflow_security_registry.sql`: Agrega `permission_prefix` y `service_client_id` a `workflow_app_registry`.
- **Flowable** gestiona sus propias tablas `ACT_*` dentro de la misma base de datos `rassini_workflow_db`.

### 4.3 Integración con IAM Corporativo (`employee-portal`)
- `ms-workflow` opera como **OAuth2 Resource Server** sin estado (`SessionCreationPolicy.STATELESS`).
- Valida tokens JWT RS256 emitidos por el IAM corporativo contra `spring.security.oauth2.resourceserver.jwt.jwk-set-uri` (y opcionalmente `issuer-uri` y `audiences`).
- `CustomJwtAuthenticationConverter` extrae:
  - `roles` y `authorities` -> normalizados con prefijo `ROLE_` (salvo que ya inicien con `ROLE_` o `CC_`).
  - `permissions` -> convertidos a `SimpleGrantedAuthority` en mayúsculas (ej. `WORKFLOW_TAREA_VER`, `POLIZA_EV_AUT_JEFE_CC`).
  - `costCenterCode` (o fallback `bu`) -> convertidos a authorities `CC_<codigo>`.
  - `sub` -> `principalName` utilizado como usuario solicitante/ejecutor.
- **Autenticación técnica S2S**: `ServiceApiKeyAuthenticationFilter` permite llamadas internas mediante el header `X-Service-Api-Key` (cuando no hay header `Authorization: Bearer`). Fija la identidad técnica a `SYSTEM_SERVICE` con `ROLE_SERVICE` y `WORKFLOW_SERVICE_INTERNAL`, ignorando cabeceras de suplantación (`X-Acting-User`, `X-Acting-Roles`, `X-Cost-Center`). Además, `completeTask` bloquea explícitamente que una identidad técnica complete tareas humanas.

---

## 5. Componentes, Servicios y Responsabilidades

| Paquete / Clase | Responsabilidad |
| :--- | :--- |
| `WorkflowApplication` | Punto de entrada Spring Boot. |
| `controller.WorkflowController` | Expone la API REST `/api/v1/workflows/**` con validación `@Valid` y autorización `@PreAuthorize`. |
| `service.WorkflowEngineService` / `WorkflowEngineServiceImpl` | Orquesta validación de aplicación autorizada, idempotencia, arranque de instancias, bandeja de tareas, `claim`, `complete`, segregación de funciones, historial, diagramas PNG/XML y notificaciones. |
| `service.impl.WorkflowAutoStepDelegate` | Implementación genérica de `JavaDelegate` (`@Component("workflowAutoStepDelegate")`) para `serviceTask` BPMN. Registra `lastAutoStepId` y `lastAutoStepExecutedAt` en variables del proceso. |
| `entity.WorkflowAppRegistry` | Catálogo de aplicaciones autorizadas (`application_code`, `allowed_process_keys`, `permission_prefix`, `service_client_id`, `active`). |
| `entity.WorkflowInstanceLink` | Vínculo entre una entidad de negocio externa (`business_entity_type`, `business_entity_id`, `business_key`) y `process_instance_id` de Flowable, con `idempotency_key` único y `@Version` (`version_lock`). |
| `entity.WorkflowTaskActionLog` | Bitácora inmutable de acciones ejecutadas sobre tareas humanas (`action_type`, `performed_by`, `performed_role`, `comment`, `idempotency_key` único). |
| `entity.WorkflowNotification` | Notificaciones generadas al crearse nuevas tareas activas para un usuario o rol. |
| `security.CorrelationIdFilter` | Propaga o genera el header `X-Correlation-Id` en MDC y respuesta HTTP. |
| `security.CustomJwtAuthenticationConverter` | Traduce claims del JWT de IAM a `GrantedAuthority` de Spring Security. |
| `security.ServiceApiKeyAuthenticationFilter` | Autentica llamadas S2S con `X-Service-Api-Key` bajo la identidad fija `SYSTEM_SERVICE`. |
| `exception.GlobalExceptionHandler` | Traduce excepciones (`400`, `403`, `404`, `409`, `500`) al contrato uniforme `ApiErrorResponse`. |

---

## 6. Independencia Respecto a Póliza Electrónica (Estado Actual y Puntos a Generalizar)

### Lo que ya es desacoplado e independiente
1. **Esquema de base de datos genérico**: Ninguna tabla de `ms-workflow` referencia requisiciones, cotizaciones ni pólizas; usa `application_code`, `business_entity_type`, `business_entity_id` y `business_key`.
2. **Registro multi-aplicación (`workflow_app_registry`)**: Ya contempla múltiples aplicaciones (`POLIZA_ELECTRONICA`, `CAPITAL_HUMANO`, `PRESUPUESTOS_CORP`) con sus `allowed_process_keys` independientes.
3. **Delegado automático genérico (`workflowAutoStepDelegate`)**: No depende de clientes ni entidades de Póliza Electrónica.

### Acoplamientos temporales existentes en el código actual (identificados para generalización futura)
1. **Mapeo de variables de compuerta (`WorkflowEngineServiceImpl.applyGatewayControlVariables`)**: Actualmente contiene un `switch` con los `taskDefinitionKey` del flujo `EVALUACION_PROVEEDORES` (por ejemplo, `ut_autorizacion_jefe_cc_contrato`, `ut_carga_cotizaciones`). Para nuevos flujos BPMN cuyos `taskDefinitionKey` no estén en ese `switch`, las variables de compuerta deben enviarse explícitamente en `variables` al invocar `/complete`, o bien generalizar el mecanismo mediante convención estándar (ej. variable `approved`).
2. **Autoridades en `@PreAuthorize` de `WorkflowController`**: Además de los permisos genéricos `WORKFLOW_*` (`WORKFLOW_INSTANCIA_VER`, `WORKFLOW_INSTANCIA_INICIAR`, `WORKFLOW_TAREA_VER`, `WORKFLOW_TAREA_COMPLETAR`, `WORKFLOW_SERVICE_INTERNAL`), actualmente incluye permisos de Póliza (`POLIZA_BANDEJA_VER`, `POLIZA_BANDEJA_AUTORIZAR`, `POLIZA_EV_REQUISICION_CREAR`, `POLIZA_EV_REQUISICION_VER_DETALLE`) como compatibilidad directa.
3. **Centro de costos por defecto**: En `startInstance`, si no se envía `costCenterCode`, el fallback actual es `"9079"`.
