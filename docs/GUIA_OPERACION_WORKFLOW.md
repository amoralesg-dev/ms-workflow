# Guía de Operación Local y Diagnóstico — `ms-workflow`

Esta guía describe cómo arrancar `ms-workflow` en ambiente **LOCAL**, verificar MySQL/Flyway, diagnosticar instancias y tareas, revisar logs y ejecutar pruebas automatizadas sin afectar otros ambientes (DEV, QA o PROD).

---

## 1. Requisitos Previos (Ambiente LOCAL)

- **Java 21** (JDK 21).
- **Maven** (o wrapper `mvnw.cmd`).
- **MySQL 8.0** ejecutándose en `localhost:3306` (por ejemplo, contenedor Docker `rasinniDB`).
- **IAM Corporativo (`employee-portal`)** ejecutándose localmente para exponer el endpoint JWKS (`/employee-portal/oauth2/jwks`).

---

## 2. Arranque Local (`profile: local`)

![Ciclo Operativo Local y Diagnóstico de ms-workflow](diagramas/operacion_workflow.png)

> Versión vectorial escalable: [operacion_workflow.svg](diagramas/operacion_workflow.svg)

El perfil `local` (`src/main/resources/application-local.yml`) utiliza las siguientes variables de entorno con valores por defecto:

| Variable de Entorno | Valor por Defecto (`local`) | Descripción |
| :--- | :--- | :--- |
| `SPRING_PROFILES_ACTIVE` | `local` | Perfil activo de Spring Boot. |
| `APP_PORT` | `8085` | Puerto HTTP de `ms-workflow`. |
| `DB_HOST` | `localhost` | Host de MySQL. |
| `DB_PORT` | `3306` | Puerto de MySQL. |
| `DB_NAME` | `rassini_workflow_db` | Base de datos (se crea automáticamente con `createDatabaseIfNotExist=true`). |
| `DB_USER` | `root` | Usuario de MySQL (en local puede usarse `workflow_app`). |
| `DB_PASSWORD` | `root` | Contraseña de MySQL. |
| `OIDC_ISSUER_URI` | `http://localhost:8083/employee-portal` | URL del emisor OIDC del IAM local (ej. `:8094` si IAM corre en 8094). |
| `OIDC_JWK_SET_URI` | `http://localhost:8083/employee-portal/oauth2/jwks` | Endpoint JWKS para validar firmas RS256. |
| `WORKFLOW_SERVICE_API_KEY` | `RASSINI_WORKFLOW_INTERNAL_KEY_2026` | API Key para llamadas S2S internas. |

### Comando de arranque en PowerShell (LOCAL)
```powershell
$env:SPRING_PROFILES_ACTIVE = "local"
$env:DB_USER = "workflow_app"
$env:DB_PASSWORD = "<PASSWORD_LOCAL>"
$env:OIDC_ISSUER_URI = "http://localhost:8094/employee-portal"
$env:OIDC_JWK_SET_URI = "http://localhost:8094/employee-portal/oauth2/jwks"

cd C:\workspace\ms-workflow
mvn spring-boot:run "-Dspring-boot.run.jvmArguments=-Xmx384m"
```

### Verificación de Salud tras el Arranque
- **Health**: `GET http://localhost:8085/actuator/health` -> debe retornar `{"status":"UP", ...}`.
- **Swagger UI**: `http://localhost:8085/swagger-ui.html`.
- **Métricas Prometheus**: `GET http://localhost:8085/actuator/prometheus`.

---

## 3. Configuración de MySQL y Flyway

Al iniciar `ms-workflow`:
1. **Flyway** (`spring.flyway.enabled: true`, `baseline-on-migrate: true`) ejecuta las migraciones en `classpath:db/migration`:
   - `V1__workflow_schema.sql`: Crea `workflow_app_registry`, `workflow_instance_link`, `workflow_task_action_log`, `workflow_notification` y las 3 aplicaciones semilla.
   - `V2__workflow_security_registry.sql`: Agrega `permission_prefix` y `service_client_id`.
2. **Hibernate** (`spring.jpa.hibernate.ddl-auto: validate`) valida que las entidades JPA coincidan con el esquema sin alterarlo.
3. **Flowable** (`flowable.database-schema-update: true`) crea/actualiza sus tablas `ACT_*` y despliega automáticamente `EVALUACION_PROVEEDORES.bpmn20.xml`.

---

## 4. Diagnóstico de Instancias y Tareas (LOCAL)

### 4.1 Consultas SQL Útiles en `rassini_workflow_db` (solo LOCAL)
```sql
-- 1. Ver aplicaciones y procesos autorizados
SELECT application_code, allowed_process_keys, permission_prefix, service_client_id, active
FROM workflow_app_registry;

-- 2. Ver instancias activas y su actividad actual
SELECT id, application_code, process_definition_key, business_key, process_instance_id,
       requested_by, cost_center_code, status, current_activity_id, created_at
FROM workflow_instance_link
ORDER BY created_at DESC
LIMIT 20;

-- 3. Ver bitácora de acciones ejecutadas sobre tareas
SELECT process_instance_id, task_id, task_definition_key, action_type,
       performed_by, comment, idempotency_key, created_at
FROM workflow_task_action_log
ORDER BY created_at DESC
LIMIT 20;

-- 4. Ver tareas activas directamente en Flowable
SELECT ID_, PROC_INST_ID_, TASK_DEF_KEY_, NAME_, ASSIGNEE_, CREATE_TIME_
FROM ACT_RU_TASK
ORDER BY CREATE_TIME_ DESC;
```

### 4.2 Diagnóstico vía API REST
- **Ver estado actual y variables**: `GET /api/v1/workflows/instances/{processInstanceId}`
- **Ver historial paso a paso**: `GET /api/v1/workflows/instances/{processInstanceId}/history`
- **Ver diagrama visual con nodo activo resaltado**: `GET /api/v1/workflows/instances/{processInstanceId}/diagram`

---

## 5. Logs, Auditoría y Recuperación

### 5.1 Configuración de Logs (`application.yml`)
- **Archivo activo**: `logs/ms-workflow.log`
- **Rotación**: `logs/archive/ms-workflow.%d{yyyy-MM-dd}.%i.log.gz` (`max-file-size: 20MB`, `max-history: 5`, `total-size-cap: 500MB`).
- **Niveles**: `com.rassini.workflow: DEBUG`, `org.springframework: INFO`, `org.hibernate: ERROR`.
- **Trazabilidad**: Cada petición recibe o propaga el header `X-Correlation-Id`, registrado en el MDC de Logback y devuelto en la respuesta HTTP y en `ApiErrorResponse`.

### 5.2 Auditoría y Recuperación ante Fallos
- **Idempotencia ante reintentos**: Si un microservicio consumidor (como `ms-poliza-electronica` vía patrón Outbox) reintenta `POST /instances` tras un timeout de red, `workflow_instance_link.idempotency_key` garantiza que no se creen instancias duplicadas.
- **Recuperación si falla el arranque por JWKS**: `SecurityConfig.jwtDecoder()` exige `spring.security.oauth2.resourceserver.jwt.jwk-set-uri` fuera del perfil `test`. Si el IAM local no está arriba, el servicio arrancará pero cualquier petición con Bearer JWT fallará al intentar descargar las llaves públicas hasta que el IAM esté disponible.
- **Limpieza en LOCAL**: Nunca ejecutar `DROP` ni `TRUNCATE` en DEV/QA/PROD. En LOCAL, si se requiere reiniciar desde cero la base `rassini_workflow_db`, detener `ms-workflow`, recrear el esquema local y volver a arrancar para que Flyway y Flowable reconstruyan las tablas limpiamente.

---

## 6. Procedimiento de Pruebas Automatizadas (Aislado con H2)

Las pruebas automatizadas (`WorkflowIntegrationTest` y `WorkflowSecurityIntegrationTest`) utilizan el perfil `test` (`application-test.yml`) con base de datos **H2 en memoria** y llaves RSA generadas al vuelo, por lo que **no tocan MySQL ni ningún ambiente externo**:

```powershell
cd C:\workspace\ms-workflow
mvn test
```

> **Nota**: En `pom.xml`, `<directory>` apunta a `${java.io.tmpdir}/rassini-build/ms-workflow`, por lo que los artefactos compilados y reportes JaCoCo se generan en el directorio temporal del sistema.
