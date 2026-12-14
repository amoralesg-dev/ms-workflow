# Matriz de Pruebas — Demo Flowable Dos Pasos (`DEMO_SOLICITUD_DOS_PASOS`)

| ID | Escenario | Usuario / Token | Acción / Endpoint | Resultado Esperado | Evidencia |
|---|---|---|---|---|---|
| D-01 | Despliegue BPMN + No regresión | `s2_solicitante` | `GET /api/v1/workflows/definitions?applicationCode=POLIZA_ELECTRONICA` | `200 OK`; incluye `DEMO_SOLICITUD_DOS_PASOS` y `EVALUACION_PROVEEDORES` | `DemoSolicitudDosPasosIntegrationTest` |
| D-02 | XML y Diagrama BPMN-DI | `s2_solicitante` | `GET /definitions/DEMO_SOLICITUD_DOS_PASOS/xml` y `/diagram` | `200 OK`; XML con `bpmndi:BPMNDiagram` y PNG > 0 bytes | `DemoSolicitudDosPasosIntegrationTest` |
| D-03 | Inicio e Idempotencia | `s2_solicitante` | `POST /api/v1/workflows/instances` (mismo `idempotencyKey`) | `201 Created` / mismo `processInstanceId`; actividad `ut_demo_captura` | `DemoSolicitudDosPasosIntegrationTest` |
| D-04 | Flujo `APPROVE` completo | `s2_solicitante` → `s2_autorizador_cc` | `COMPLETE` → `APPROVE` | `COMPLETED` en `end_demo_aprobado`; notificación e historial registrados | `DemoSolicitudDosPasosIntegrationTest` |
| D-05 | Flujo `REJECT` | `s2_autorizador_cc` | `REJECT` sin comentario (`400`) y con comentario (`200`) | Exige comentario; termina en `end_demo_rechazado` | `DemoSolicitudDosPasosIntegrationTest` |
| D-06 | Ciclo `RETURN` | `s2_autorizador_cc` → `s2_solicitante` → `s2_autorizador_cc` | `RETURN` → `COMPLETE` → `APPROVE` | Regresa a `ut_demo_captura`, conserva historial/comentarios y aprueba | `DemoSolicitudDosPasosIntegrationTest` |
| D-07 | Segregación de funciones | `s2_solicitante` en `ut_demo_autorizacion` | `POST /tasks/{id}/complete` (`APPROVE`) | `403 Forbidden` (`AccessDeniedException`) | `DemoSolicitudDosPasosIntegrationTest` |
| D-08 | Usuario sin permiso | `s2_comprador` en `ut_demo_autorizacion` | `POST /tasks/{id}/complete` (`APPROVE`) | `403 Forbidden` (`AccessDeniedException`) | `DemoSolicitudDosPasosIntegrationTest` |
| D-09 | Token inválido | `{{invalid_token}}` | `GET /api/v1/workflows/definitions` | `401 Unauthorized` | Postman Carpeta G |
