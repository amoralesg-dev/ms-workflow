# Estrategia Técnica de Despliegue — `ms-workflow` (Propuesta)

> **Estado:** Documento de arquitectura y preparación (sin cambios aplicados en pipelines ni infraestructura).
> **Convención oficial de ramas:** minúsculas (`dev`, `qa`, `main`).

---

## 1. Homologación de Pipelines (GitHub Actions)

- **Estado actual:** `.github/workflows/ci-dev.yml` escucha `branches: [DEV, main]` y ejecuta `deploy-dev` solo en `refs/heads/DEV`.
- **Homologación futura (cuando se autorice activar CD):**
  - Cambiar `DEV` → `dev` y `refs/heads/DEV` → `refs/heads/dev` en `ci-dev.yml`.
  - Crear `ci-qa.yml` (`push` a `qa` con aprobación de entorno GitHub `qa`) y `ci-prod.yml` (`push` a `main` con aprobación obligatoria en entorno `production`).
  - **Runners:** self-hosted Windows X64 etiquetados por ambiente (`[self-hosted, Windows, X64, backend, ms-workflow, dev|qa|prod]`).

## 2. Requisitos de Infraestructura y Runtime

- **Runtime:** Java 21 (Temurin LTS).
- **Servicio Windows (NSSM):** `ms-workflow-dev` / `ms-workflow-qa` / `ms-workflow-prod` ejecutando `java -jar C:\apps\ms-workflow\ms-workflow.jar` con perfil activo (`--spring.profiles.active=dev|qa|prod`).
- **Base de datos MySQL 8 independiente:** esquema dedicado (`rassini_workflow_db` por ambiente, sin compartir BD con IAM ni Póliza).
- **Migraciones Flyway:** `V1` a `V9` aplicadas automáticamente al arranque (`spring.flyway.enabled=true`, `hibernate.ddl-auto=validate`).

## 3. Configuración y Variables de Entorno por Ambiente

| Variable | LOCAL | DEV | QA | PROD |
|---|---|---|---|---|
| `SPRING_PROFILES_ACTIVE` | `local` | `dev` | `qa` | `prod` |
| `APP_PORT` | `8085` | `8085` | `8085` | `8085` |
| `DB_HOST` / `DB_NAME` / `DB_USER` / `DB_PASSWORD` | Local MySQL | MySQL DEV (secret) | MySQL QA (secret) | MySQL PROD (secret) |
| `OIDC_ISSUER_URI` / `OIDC_JWK_SET_URI` | `http://localhost:8083/employee-portal` | IAM DEV | IAM QA | IAM PROD |
| `WORKFLOW_PORTAL_BASE_URL` | `http://localhost:4200/employee-portal` | `https://<dev-host>/employee-portal` | `https://<qa-host>/employee-portal` | `https://<prod-host>/employee-portal` |
| `WORKFLOW_APPROVALS_PATH` | `/workflows/mis-aprobaciones` | `/workflows/mis-aprobaciones` | `/workflows/mis-aprobaciones` | `/workflows/mis-aprobaciones` |
| `WORKFLOW_EMAIL_TRANSPORT` | `smtp` o `simulated` | `smtp` | `smtp` | `smtp` |
| `WORKFLOW_EMAIL_OVERRIDE_TO` | `amoralesg@rassini.com` (solo pruebas) | Vacío o buzón pruebas DEV | Vacío o buzón pruebas QA | **Vacío (prohibido en PROD)** |
| `WORKFLOW_EMAIL_SUBJECT_PREFIX` | `[PRUEBA LOCAL - WORKFLOW V2]` | `[DEV]` | `[QA]` | Vacío |
| `EMAIL_HOST` / `EMAIL_PORT` / `EMAIL_USERNAME` / `EMAIL_PASSWORD` | `smtp.office365.com:587` (STARTTLS) | Secretos de entorno | Secretos de entorno | Secretos de entorno |

## 4. Health Checks y Validación Post-Despliegue

1. `GET http://<host>:8085/actuator/health` → `HTTP 200` (`status: UP`, DB y Flowable activos).
2. `GET http://<host>:8085/api/v1/workflows/definitions` con JWT RS256 válido → `HTTP 200`.
3. Verificar en `flyway_schema_history` migraciones `V1..V9` con `success=1`.

## 5. Orden de Despliegue y Dependencias

1. **MySQL** (respaldo previo obligatorio antes de aplicar nuevas migraciones).
2. **`employee-portal` (IAM + BFF)** — expone JWKS, catálogos dinámicos y proxy BFF.
3. **`ms-workflow`** — aplica Flyway `V8`/`V9`, valida JWT contra IAM y habilita Outbox.
4. **`employee-portal-ui`** — habilita `Mis aprobaciones` con auto-enfoque por `?taskId=` y `Mis delegaciones` con selectores dinámicos (actualmente en `feature/cambios-workflow` commit `eea7c2a`, pendiente de promoción).
5. **Aplicaciones consumidoras** (`ms-poliza-electronica`, `poliza-electronica-ui`).

## 6. Estrategia de Rollback

1. Detener servicio Windows (`net stop ms-workflow-<env>`).
2. Restaurar JAR respaldado desde `C:\apps\ms-workflow\backup\ms-workflow-<run>.jar`.
3. Si hubo migración Flyway incompatible, restaurar respaldo MySQL previo al despliegue (no usar rollback destructivo sobre instancias Flowable activas).
4. Reiniciar servicio y validar `/actuator/health`.
