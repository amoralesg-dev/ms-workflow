# Manual Paso a Paso — Demo Flowable de Dos Pasos (`DEMO_SOLICITUD_DOS_PASOS`)

## 1. Requisitos previos (arquitectura existente)
- `employee-portal` (IAM OIDC): `http://localhost:8083/employee-portal`
- `ms-poliza-electronica`: `http://localhost:8084`
- `ms-workflow` (Flowable 7.2.0): `http://localhost:8085`
- MySQL LOCAL (`rasinniDB:3306`)

## 2. Importar en Postman Desktop
1. Importar el entorno: `docs/demo-dos-pasos/postman/DEMO_FLOWABLE_LOCAL.postman_environment.json`.
2. Importar la colección: `docs/demo-dos-pasos/postman/DEMO_FLOWABLE_DOS_PASOS.postman_collection.json`.
3. Seleccionar el entorno **DEMO Flowable Dos Pasos - LOCAL**.

## 3. Obtener tokens humanos OAuth2 + PKCE (RS256)
En la pestaña **Authorization** de la colección (o en una petición auxiliar), configurar manualmente **OAuth 2.0**:
- **Grant Type:** `Authorization Code (With PKCE)`
- **Code Challenge Method:** `SHA-256`
- **Callback URL:** `https://oauth.pstmn.io/v1/callback`
- **Auth URL:** `{{iam_base_url}}/oauth2/authorize`
- **Access Token URL:** `{{iam_base_url}}/oauth2/token`
- **Client ID:** `rassini-postman-test-client` *(cliente público, **sin Client Secret**)*
- **Scope:** `openid profile email roles permissions`
- **Client Authentication:** `Send client credentials in body`

Obtener dos tokens RS256 (sin usar `/api/v1/auth/login` HS384):
1. Iniciar sesión con `s2_solicitante` → copiar `access_token` en `s2_solicitante_token`.
2. Iniciar sesión con `s2_autorizador_cc` → copiar `access_token` en `s2_autorizador_cc_token`.

## 4. Secuencia de demostración (Carpetas A → H)
1. **Carpeta A (Autenticación):** validar ambos tokens y claims (`sub` y `permissions`).
2. **Carpeta B (Definición BPMN):** consultar definición activa, XML BPMN y diagrama PNG de `DEMO_SOLICITUD_DOS_PASOS`.
3. **Carpeta C (Inicio):** iniciar instancia con `s2_solicitante` (`DEMO-2PASOS-001`) y verificar idempotencia.
4. **Carpeta D (Solicitante):** consultar `my-tasks` y completar `ut_demo_captura` con `action = COMPLETE`.
5. **Carpeta E (Autorizador):** consultar tareas pendientes y notificaciones de `s2_autorizador_cc`, marcar notificación leída y ejecutar `APPROVE`.
6. **Carpeta F (Rechazo y Devolución):**
   - Instancia `DEMO-2PASOS-REJ-001` → completar captura → `REJECT` con comentario → estado `COMPLETED` (`end_demo_rechazado`).
   - Instancia `DEMO-2PASOS-RET-001` → completar captura → `RETURN` con comentario → vuelve a `ut_demo_captura` para `s2_solicitante` → corregir y `COMPLETE` → `APPROVE` final.
7. **Carpeta G (Seguridad):** probar segregación de funciones (`s2_solicitante` intenta aprobar → `403`) y token inválido (`401`).
8. **Carpeta H (Auditoría):** consultar historial, notificaciones y diagrama; opcionalmente ejecutar `CONSULTAS_AUDITORIA.sql` en MySQL LOCAL.
