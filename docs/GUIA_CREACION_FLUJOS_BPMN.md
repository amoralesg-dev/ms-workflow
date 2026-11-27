# Guía de Creación de Flujos BPMN 2.0 en `ms-workflow`

Esta guía explica paso a paso cómo diseñar, registrar, versionar y probar un nuevo flujo de aprobación en `ms-workflow` utilizando **Flowable 7.2.0** y el **IAM corporativo**.

---

## 1. Convenciones y Requisitos Previos

- **Ubicación de archivos BPMN**: `src/main/resources/processes/`
- **Extensión obligatoria**: `*.bpmn20.xml` (requerida por `flowable.process-definition-location-prefix: classpath*:/processes/`).
- **Namespace Flowable**: `xmlns:flowable="http://flowable.org/bpmn"`.
- **Atributo ejecutable**: El elemento `<process>` debe incluir `isExecutable="true"` y un `id` único (este `id` será el `processDefinitionKey`).

---

## 2. Elementos BPMN Soportados en la Implementación Actual

| Elemento BPMN | Etiqueta XML | Uso en `ms-workflow` |
| :--- | :--- | :--- |
| Evento de inicio | `<startEvent id="..." name="..."/>` | Punto de entrada al invocar `POST /api/v1/workflows/instances`. |
| Evento de fin | `<endEvent id="..." name="..."/>` | Finaliza la instancia y cambia `workflow_instance_link.status` a `COMPLETED`. |
| Tarea humana | `<userTask id="..." name="..." flowable:assignee="..." flowable:candidateGroups="..."/>` | Aparece en `/tasks/my-tasks` para el usuario asignado o con el rol/permiso indicado. |
| Tarea automática | `<serviceTask id="..." name="..." flowable:delegateExpression="${workflowAutoStepDelegate}"/>` | Ejecuta el bean `WorkflowAutoStepDelegate`, dejando trazabilidad (`lastAutoStepId`, `lastAutoStepExecutedAt`). |
| Compuerta exclusiva | `<exclusiveGateway id="..." name="..."/>` | Bifurca el flujo evaluando expresiones UEL en los `<sequenceFlow>` salientes. |
| Flujo condicional | `<sequenceFlow ...><conditionExpression xsi:type="tFormalExpression"><![CDATA[${condicion}]]></conditionExpression></sequenceFlow>` | Evalúa variables del proceso (`Boolean`, `Number`, `String`). |

---

## 3. Convenciones de Nombres de Tareas y Acciones Permitidas

El motor determina las acciones permitidas (`allowedActions`) en `WorkflowEngineServiceImpl.determineAllowedActions(taskDefinitionKey)`:

- Si el `id` de la `<userTask>` comienza con **`ut_autorizacion_`**:
  - Acciones permitidas: `["APPROVE", "REJECT", "RETURN"]`.
  - **Comentario obligatorio**: Si la acción es `REJECT` o `RETURN`, el campo `comment` es obligatorio (de lo contrario retorna `400 Bad Request`).
  - **Segregación de funciones (SoD)**: Si la tarea comienza con `ut_autorizacion_` o alguno de sus `candidateGroups` contiene `_AUT_` o `_VOBO_`, el motor impide que el usuario `requestedBy` apruebe/complete su propia solicitud (`403 Forbidden`).
- Para cualquier otro `id` de `<userTask>` (ej. `ut_captura_solicitud`, `ut_corregir_datos`):
  - Acciones permitidas: `["COMPLETE"]`.

---

## 4. Cómo Asignar Aprobadores Utilizando el IAM Corporativo

`ms-workflow` **no utiliza usuarios ni grupos locales de Flowable**. La autorización de tareas se resuelve contra las authorities extraídas del JWT emitido por el IAM corporativo (`employee-portal`):

1. **Asignación directa al solicitante**:
   ```xml
   <userTask id="ut_captura_solicitud"
             name="Captura de Solicitud"
             flowable:assignee="${requestedBy}"
             flowable:candidateGroups="CH_VACACIONES_CREAR"/>
   ```
   - `ms-workflow` inyecta automáticamente la variable `requestedBy` con el `sub` (username) del usuario autenticado que inició la instancia.
   - Si `assignee` está definido, `canUserAccessTask` exige que `task.getAssignee().equalsIgnoreCase(username)` **y** que el usuario posea al menos un grupo en `candidateGroups`.

2. **Asignación a un grupo de aprobadores (bandeja compartida)**:
   ```xml
   <userTask id="ut_autorizacion_jefe"
             name="Autorización de Jefe Inmediato"
             flowable:candidateGroups="CH_VACACIONES_AUT_JEFE"/>
   ```
   - No se define `flowable:assignee` para que cualquier usuario con el permiso o rol `CH_VACACIONES_AUT_JEFE` en IAM vea la tarea en `GET /api/v1/workflows/tasks/my-tasks` y pueda reclamarla (`POST /tasks/{id}/claim`) o completarla (`POST /tasks/{id}/complete`).
   - **Normalización de authorities**: Tanto los `candidateGroups` del BPMN como los `roles`/`permissions` del JWT se normalizan en `WorkflowEngineServiceImpl.normalizeAuthorities`: si no inician con `ROLE_` o `CC_`, se les antepone `ROLE_` en mayúsculas para la comparación. Por ejemplo, un permiso `CH_VACACIONES_AUT_JEFE` en el claim `permissions` del JWT coincide con `flowable:candidateGroups="CH_VACACIONES_AUT_JEFE"`.

---

## 5. Tutorial Paso a Paso: Crear, Registrar y Versionar un Flujo Nuevo

### Paso 1: Crear el archivo BPMN 2.0

![Ejemplo de Flujo Nuevo BPMN - SOLICITUD_VACACIONES](diagramas/ejemplo_flujo_nuevo.png)

> Versión vectorial escalable: [ejemplo_flujo_nuevo.svg](diagramas/ejemplo_flujo_nuevo.svg)

Crear el archivo `src/main/resources/processes/SOLICITUD_VACACIONES.bpmn20.xml`:

```xml
<?xml version="1.0" encoding="UTF-8"?>
<definitions xmlns="http://www.omg.org/spec/BPMN/20100524/MODEL"
             xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
             xmlns:flowable="http://flowable.org/bpmn"
             targetNamespace="http://www.rassini.com/bpmn/capital-humano">

    <process id="SOLICITUD_VACACIONES" name="Solicitud de Vacaciones" isExecutable="true">

        <startEvent id="start_vacaciones" name="Inicio Solicitud"/>

        <userTask id="ut_autorizacion_jefe"
                  name="Autorización Jefe Inmediato"
                  flowable:candidateGroups="CH_VACACIONES_AUT_JEFE"/>

        <exclusiveGateway id="gw_decision_jefe" name="¿Aprobado por Jefe?"/>

        <serviceTask id="st_notifica_aprobacion"
                     name="Registro Automático de Aprobación"
                     flowable:delegateExpression="${workflowAutoStepDelegate}"/>

        <userTask id="ut_corregir_solicitud"
                  name="Ajustar Fechas de Solicitud"
                  flowable:assignee="${requestedBy}"
                  flowable:candidateGroups="CH_VACACIONES_CREAR"/>

        <endEvent id="end_aprobado" name="Solicitud Aprobada"/>

        <sequenceFlow id="f1" sourceRef="start_vacaciones" targetRef="ut_autorizacion_jefe"/>
        <sequenceFlow id="f2" sourceRef="ut_autorizacion_jefe" targetRef="gw_decision_jefe"/>

        <sequenceFlow id="f_aprobado" name="Aprobado" sourceRef="gw_decision_jefe" targetRef="st_notifica_aprobacion">
            <conditionExpression xsi:type="tFormalExpression"><![CDATA[${aprobadoJefe == true}]]></conditionExpression>
        </sequenceFlow>
        <sequenceFlow id="f_rechazado" name="Rechazado" sourceRef="gw_decision_jefe" targetRef="ut_corregir_solicitud">
            <conditionExpression xsi:type="tFormalExpression"><![CDATA[${aprobadoJefe == false}]]></conditionExpression>
        </sequenceFlow>

        <sequenceFlow id="f_reintento" sourceRef="ut_corregir_solicitud" targetRef="ut_autorizacion_jefe"/>
        <sequenceFlow id="f_fin" sourceRef="st_notifica_aprobacion" targetRef="end_aprobado"/>

    </process>
</definitions>
```

> **Nota importante sobre variables de compuerta en flujos nuevos**: Dado que `applyGatewayControlVariables` solo calcula automáticamente las variables de `EVALUACION_PROVEEDORES`, al completar `ut_autorizacion_jefe` en este flujo nuevo el consumidor debe enviar `"variables": { "aprobadoJefe": true }` (o `false` en rechazo) en el cuerpo de `POST /api/v1/workflows/tasks/{id}/complete`.

### Paso 2: Registrar el `processDefinitionKey` en `workflow_app_registry`
Para que una aplicación pueda consultar e iniciar el proceso, su `application_code` debe estar activo en `workflow_app_registry` y el `processDefinitionKey` debe figurar en `allowed_process_keys` (lista separada por comas).
- En la migración `V1__workflow_schema.sql`, `CAPITAL_HUMANO` ya incluye `SOLICITUD_VACACIONES`.
- Para una aplicación nueva o un proceso nuevo, se debe crear una nueva migración Flyway (ej. `V3__register_new_workflow.sql`) que inserte o actualice `workflow_app_registry`.

### Paso 3: Publicación y Versionado Automático
1. Al arrancar `ms-workflow`, Flowable detecta el archivo en `classpath*:/processes/` y lo despliega en `ACT_RE_PROCDEF` con `VERSION_ = 1`.
2. Si posteriormente modificas el XML del mismo `process id`:
   - Flowable compara el contenido del recurso y crea automáticamente una nueva versión (`VERSION_ = 2`).
   - Las instancias en vuelo continúan ejecutándose en la `VERSION_ = 1` sin romperse.
   - Las nuevas instancias iniciadas mediante `POST /api/v1/workflows/instances` utilizan siempre `latestVersion()`.
3. **Coordenadas gráficas**: Si el XML no incluye etiquetas `<bpmndi:BPMNDiagram>`, `WorkflowEngineServiceImpl.ensureGraphicCoordinates` genera automáticamente coordenadas en cuadrícula para que `GET /instances/{id}/diagram` siempre entregue un PNG válido.

---

## 6. Capacidades Implementadas vs. Funcionalidades Futuras

| Capacidad | Estado Actual | Detalle |
| :--- | :---: | :--- |
| Auto-despliegue de `*.bpmn20.xml` desde `classpath*:/processes/` | **Implementado** | Activo al arranque del microservicio. |
| Versionado automático por cambios en XML | **Implementado** | Gestionado nativamente por Flowable (`latestVersion()`). |
| Validación de aplicación y procesos permitidos (`workflow_app_registry`) | **Implementado** | Valida `applicationCode` y `allowed_process_keys`. |
| Segregación de funciones (solicitante != aprobador) | **Implementado** | Activo en tareas `ut_autorizacion_*` y grupos `_AUT_`/`_VOBO_`. |
| Generación automática de diagrama PNG y descarga de XML | **Implementado** | Endpoints `/diagram` y `/xml`. |
| Despliegue dinámico de BPMN vía API REST (upload en caliente) | **No implementado** | Pendiente para fases futuras; hoy requiere empaquetar en `processes/`. |
| Modeler visual integrado (editor web BPMN) | **No implementado** | Los XML se editan con herramientas externas (ej. Camunda Modeler / VS Code). |
| Temporizadores (`timerEvent`) y jobs asíncronos | **No implementado** | `flowable.async-executor-activate` está en `false`. |
| Mapeo genérico de variables de compuerta sin `switch` | **Pendiente** | Actualmente `applyGatewayControlVariables` tiene casos explícitos para `EVALUACION_PROVEEDORES`. |
