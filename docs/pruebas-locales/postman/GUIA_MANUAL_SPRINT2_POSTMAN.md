# Guía Manual de Postman — Sprint 2 (`ms-workflow` + IAM OAuth2 PKCE)

Esta guía permite ejecutar las pruebas del Sprint 2 en **Postman Desktop** utilizando el entorno ya importado (`Rassini_Workflow_LOCAL.postman_environment.json`), tanto si se importa la colección reconstruida (`V1`/`V2`/`V3`) como si se ejecutan las peticiones manualmente sin importar ninguna colección.

> **Importante:** No utilizar tokens HS384 de `POST /employee-portal/api/v1/auth/login`. `ms-workflow` acepta únicamente JWT **RS256** emitidos por Spring Authorization Server (IAM).

---

## 1. Obtener token humano OAuth2 (Authorization Code + PKCE S256)

En Postman Desktop (en una petición o en la pestaña **Authorization** de la colección) seleccionar **Type: `OAuth 2.0`**:

| Campo | Valor |
|---|---|
| **Add authorization data to** | `Request Headers` |
| **Header Prefix** | `Bearer` |
| **Token Name** | `Rassini IAM PKCE Token` |
| **Grant Type** | `Authorization Code (With PKCE)` |
| **Callback URL** | `https://oauth.pstmn.io/v1/callback` |
| **Auth URL** | `{{iam_base_url}}/oauth2/authorize` |
| **Access Token URL** | `{{iam_base_url}}/oauth2/token` |
| **Client ID** | `rassini-postman-test-client` |
| **Client Secret** | *(dejar vacío — cliente público PKCE)* |
| **Code Challenge Method** | `SHA-256` |
| **Scope** | `openid profile email roles permissions` |
| **Client Authentication** | `Send client credentials in body` |

Repetir **Get New Access Token** para cada usuario humano de prueba (cerrando sesión en el navegador entre usuarios si aplica) y guardar el `access_token` en el entorno LOCAL:

- `s2_solicitante` → `s2_solicitante_token`
- `s2_comprador` → `s2_comprador_token`
- `s2_autorizador_cc` → `s2_autorizador_cc_token`
- `s2_contraloria` → `s2_contraloria_token`

---

## 2. Peticiones HTTP manuales (alternativa sin importar colección)

Seleccionar el entorno **Rassini Workflow - LOCAL** (`workflow_base_url = http://localhost:8085`).

### 2.1 GET Definiciones BPMN
- **Método / URL:** `GET {{workflow_base_url}}/api/v1/workflows/definitions?applicationCode=POLIZA_ELECTRONICA`
- **Header:** `Authorization: Bearer {{s2_solicitante_token}}`
- **Resultado esperado:** `200 OK` con la definición `EVALUACION_PROVEEDORES`.

### 2.2 POST Iniciar instancia (`SPRINT2-EVAL-002`)
- **Método / URL:** `POST {{workflow_base_url}}/api/v1/workflows/instances`
- **Headers:**
  - `Authorization: Bearer {{s2_solicitante_token}}`
  - `Content-Type: application/json`
- **Body (`raw` JSON):**
```json
{
  "applicationCode": "POLIZA_ELECTRONICA",
  "processDefinitionKey": "EVALUACION_PROVEEDORES",
  "businessKey": "SPRINT2-EVAL-002",
  "variables": {
    "proveedorNombre": "Proveedor Prueba Sprint 2",
    "montoEstimado": 25000,
    "moneda": "MXN"
  }
}
```
- **Resultado esperado:** `201 Created`. Copiar `processInstanceId` → variable `current_instance_id` y el primer `taskId` → variable `current_task_id`.

### 2.3 GET Mis tareas pendientes
- **Método / URL:** `GET {{workflow_base_url}}/api/v1/workflows/tasks/my-tasks?applicationCode=POLIZA_ELECTRONICA&page=0&size=20`
- **Header:** `Authorization: Bearer {{s2_solicitante_token}}` *(cambiar al token del rol correspondiente según la etapa: `s2_comprador_token`, `s2_autorizador_cc_token`, `s2_contraloria_token`)*
- **Resultado esperado:** `200 OK` listando la tarea activa de `SPRINT2-EVAL-002`.

### 2.4 POST Completar tarea activa
- **Método / URL:** `POST {{workflow_base_url}}/api/v1/workflows/tasks/{{current_task_id}}/complete`
- **Headers:**
  - `Authorization: Bearer {{s2_solicitante_token}}` *(usar el token del usuario autorizado para la tarea actual)*
  - `Content-Type: application/json`
- **Body (`raw` JSON):**
```json
{
  "variables": {
    "accion": "APROBAR",
    "comentario": "Validacion manual Sprint 2"
  }
}
```
- **Resultado esperado:** `200 OK` avanzando a la siguiente actividad del flujo BPMN.
