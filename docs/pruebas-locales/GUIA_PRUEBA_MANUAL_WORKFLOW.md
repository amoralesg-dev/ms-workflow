# Guía de Prueba Manual Local — `ms-workflow` (Sprint 2)

**Repositorio:** `C:\workspace\ms-workflow` (rama `dev`)  
**Base EXCLUSIVA de pruebas:** `rassini_workflow_s0201_test` (MySQL `8.0.45` en contenedor local `rasinniDB`)  
**Puerto sugerido:** `18085`  
**Restricción crítica:** **NUNCA** apuntar estas pruebas a `rassini_workflow_db`, ni a ambientes DEV/QA/PROD.

---

## 1. Prerrequisitos

1. Docker Desktop activo con el contenedor local `rasinniDB` en ejecución (`docker ps --filter name=rasinniDB`).
2. Portal de Empleados / IAM LOCAL en ejecución en `http://localhost:8083/employee-portal` (JWKS en `http://localhost:8083/employee-portal/oauth2/jwks`).
3. Cuenta MySQL `workflow_app@%` con permisos sobre `rassini_workflow_s0201_test` (ya configurada en `S02-01`).
4. Variables de entorno locales (ingresadas manualmente en tu sesión PowerShell, **sin guardar contraseñas en archivos**):

```powershell
$env:SPRING_PROFILES_ACTIVE = "local"
$env:APP_PORT               = "18085"
$env:DB_HOST                = "localhost"
$env:DB_PORT                = "3306"
$env:DB_NAME                = "rassini_workflow_s0201_test"
$env:DB_USER                = "workflow_app"
$env:DB_PASSWORD            = Read-Host "DB_PASSWORD (workflow_app)" -AsSecureString | ForEach-Object { [Runtime.InteropServices.Marshal]::PtrToStringAuto([Runtime.InteropServices.Marshal]::SecureStringToBSTR($_)) }
```

---

## 2. Procedimiento Paso a Paso (17 Puntos de Validación)

### Paso 1 y 2 — Arrancar MySQL Docker y `ms-workflow` en `rassini_workflow_s0201_test`
```powershell
docker start rasinniDB
Set-Location C:\workspace\ms-workflow
mvn spring-boot:run
```
Confirmar en consola:
- `Database: jdbc:mysql://localhost:3306/rassini_workflow_s0201_test?...&nullCatalogMeansCurrent=true (MySQL 8.0)`
- `Schema rassini_workflow_s0201_test is up to date. No migration necessary.` (o aplicación de `V1`–`V4` en primer arranque).
- `Started WorkflowApplication in ... seconds`.

### Paso 3 y 4 — Verificar `/actuator/health` y Swagger UI
Ejecutar `.\docs\pruebas-locales\scripts\01-verificar-servicios.ps1 -BaseUrl http://localhost:18085` o abrir en navegador:
- Health: `http://localhost:18085/actuator/health` -> debe responder `{"status":"UP", "components":{"db":{"status":"UP","details":{"database":"MySQL"}}}}`.
- Swagger UI: `http://localhost:18085/swagger-ui/index.html`.

### Paso 5 — Autenticación mediante IAM LOCAL real
Obtener un `access_token` JWT vigente desde el Portal de Empleados / IAM LOCAL (`http://localhost:8083/employee-portal`) para un usuario autorizado (ver [MATRIZ_PERMISOS_PRUEBA_IAM.md](MATRIZ_PERMISOS_PRUEBA_IAM.md)) y cargarlo en memoria sin imprimirlo:
```powershell
$env:WF_TOKEN = Read-Host "Pegar JWT de IAM LOCAL"
```
> Si los usuarios existentes en IAM LOCAL no cuentan con los permisos requeridos, **NO crear usuarios/roles ni alterar MFA**; marcar el escenario como `BLOCKED` en [CASOS_PRUEBA_E2E_WORKFLOW.md](CASOS_PRUEBA_E2E_WORKFLOW.md).

### Paso 6 — Consultar definiciones BPMN
```powershell
.\docs\pruebas-locales\scripts\02-consultar-definiciones.ps1 -BaseUrl http://localhost:18085 -ApplicationCode POLIZA_ELECTRONICA
```
Validar que aparezca `EVALUACION_PROVEEDORES` (y **NO** `SOLICITUD_VACACIONES_TEST`, ya que este último es exclusivo de `src/test/resources/`).

### Paso 7 y 8 — Iniciar instancia de `EVALUACION_PROVEEDORES` y revisar tareas generadas
```powershell
.\docs\pruebas-locales\scripts\03-iniciar-proceso.ps1 `
  -BaseUrl http://localhost:18085 `
  -ApplicationCode POLIZA_ELECTRONICA `
  -ProcessKey EVALUACION_PROVEEDORES `
  -BusinessKey "MANUAL-S02-001" `
  -EntityType "REQUISICION" `
  -EntityId "99001" `
  -CostCenterCode "9079"
```
Guardar el `processInstanceId` y el `taskId` devueltos.

### Paso 9 y 14 — Consultar bandeja personal, resumen y notificaciones
```powershell
.\docs\pruebas-locales\scripts\04-consultar-bandeja-y-notificaciones.ps1 -BaseUrl http://localhost:18085 -ApplicationCode POLIZA_ELECTRONICA
```
Validar:
- `GET /api/v1/workflows/tasks/my-tasks` lista la tarea asignada o por `candidateGroup`.
- `GET /api/v1/workflows/tasks/my-tasks/summary` reporta `totalPendingTasks` y `unreadNotifications`.
- `GET /api/v1/workflows/notifications?unreadOnly=true` muestra la notificación `TASK_ASSIGNED`.

### Paso 10, 11 y 12 — Reclamar, completar y aprobar/rechazar tarea
```powershell
.\docs\pruebas-locales\scripts\05-reclamar-y-completar-tarea.ps1 `
  -BaseUrl http://localhost:18085 `
  -TaskId "<TASK_ID>" `
  -Action "APPROVE" `
  -Comment "Aprobacion manual validada en S02" `
  -ClaimFirst
```
> Para tareas de captura inicial usar `-Action "COMPLETE"`. Para rechazo/devolución usar `-Action "REJECT"` o `"RETURN"` (comentario obligatorio).

### Paso 13 — Consultar historial y diagrama BPMN
```powershell
.\docs\pruebas-locales\scripts\06-consultar-historial-y-diagrama.ps1 -BaseUrl http://localhost:18085 -InstanceId "<INSTANCE_ID>"
```
Guarda el PNG del diagrama en `C:\Temp\workflow-diagram.png` (o ruta indicada) y muestra el historial completo.

### Paso 15 — Marcar notificación como leída
```powershell
Invoke-RestMethod -Method Patch -Uri "http://localhost:18085/api/v1/workflows/notifications/<NOTIF_ID>/read" -Headers @{ Authorization = "Bearer $env:WF_TOKEN" }
```
Volver a consultar `/tasks/my-tasks/summary` y confirmar que `unreadNotifications` disminuyó en 1.

### Paso 16 — Reiniciar `ms-workflow` y comprobar persistencia
1. Detener `ms-workflow` (`Ctrl+C`) y volver a ejecutar `mvn spring-boot:run` con las mismas variables.
2. Confirmar que Flyway reporta `No migration necessary`.
3. Ejecutar `06-consultar-historial-y-diagrama.ps1` con el mismo `<INSTANCE_ID>` y verificar que el historial y estado persisten intactos en `rassini_workflow_s0201_test`.

### Paso 17 — Probar denegación de acceso con otro usuario
1. Cargar en `$env:WF_TOKEN` el JWT de un segundo usuario sin permisos sobre `POLIZA_ELECTRONICA` (o de otra aplicación).
2. Consultar `GET http://localhost:18085/api/v1/workflows/instances/<INSTANCE_ID>`.
3. Confirmar respuesta **`HTTP 403 Forbidden`** con `correlationId` en el cuerpo.

---

## 3. Demostración Multaplicación (Objetivo 3)

- **En pruebas automatizadas:** `SOLICITUD_VACACIONES_TEST.bpmn20.xml` vive en `src/test/resources/processes/` y **no se empaqueta** en `ms-workflow.jar` (verificado con `jar tf`). Esto demuestra reutilización multiaplicación sin contaminar ambientes reales.
- **Procedimiento temporal y reversible (solo si deseas probarlo manualmente contra `rassini_workflow_s0201_test`):**
  1. **NO** copiar el BPMN a `src/main/resources/processes/`.
  2. Ejecutar temporalmente con propiedad de arranque apuntando a una carpeta externa fuera del repo:
     `--flowable.process-definition-location-prefix=file:/C:/Temp/bpmn-demo/` (colocando ahí una copia temporal de `SOLICITUD_VACACIONES_TEST.bpmn20.xml`).
  3. Registrar temporalmente `APP_CAPITAL_HUMANO_SYN` únicamente en `rassini_workflow_s0201_test.workflow_app_registry`.
  4. Al concluir la demo, eliminar el registro de `rassini_workflow_s0201_test` y borrar `C:\Temp\bpmn-demo\`.
