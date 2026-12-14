# Definición Funcional Corporativa: Delegaciones y Suplencias (S02-09 y S02-10)

## 1. Principio General (Corporativo `ms-workflow`)

La delegación en `ms-workflow` representa una **transferencia temporal de la facultad de aprobación del titular al sustituto**. Esta definición es corporativa para todas las aplicaciones integradas con `ms-workflow` y no es exclusiva de Póliza Electrónica.

**Regla principal:** Quien recibe una delegación válida puede ejercer las facultades de aprobación del titular dentro del alcance y vigencia de dicha delegación, **aunque no tenga su mismo puesto, jerarquía, rol permanente ni límites monetarios personales**.

---

## 2. Reglas Funcionales Obligatorias

1. **Sin requisitos de rol permanente para el sustituto:** No se exigen al sustituto los `candidateGroups` ni los permisos permanentes del titular.
2. **Evaluación basada en la autoridad efectiva del titular:** La autorización para aprobar se evalúa utilizando la autoridad efectiva del titular en IAM, no la autoridad personal del sustituto. Si el titular pierde su facultad de autorización, la delegación deja de surtir efecto.
3. **Sin restricciones adicionales no solicitadas:**
   - No aplican límites monetarios especiales adicionales para delegaciones.
   - No existe un catálogo de aprobaciones especiales excluidas por defecto.
   - No aplican restricciones adicionales por jerarquía organizacional entre titular y sustituto.
4. **Alcance y vigencia estrictos:**
   - Las delegaciones de tarea (S02-09) aplican exclusivamente a la tarea delegada durante su vigencia.
   - Las suplencias programadas (S02-10) requieren obligatoriamente un alcance explícito (`applicationCode`); no se permiten delegaciones globales sin alcance.
5. **Usuarios activos en IAM:** Tanto al crear la delegación/suplencia como al ejecutar la aprobación, titular y sustituto deben existir y estar habilitados (`enabled = true`) en IAM.
6. **Segregación de funciones (SoD):** Se mantiene estrictamente que el solicitante (`requestedBy`) no puede aprobar su propia solicitud, ni siquiera mediante delegación.
7. **Prohibición de subdelegación:** Un sustituto no puede volver a delegar una tarea recibida por delegación.
8. **Sin alteración de IAM:** La delegación no modifica ni agrega roles o permisos permanentes en IAM.
9. **Aislamiento de bandeja y acciones:** El sustituto únicamente puede consultar y aprobar las tareas cubiertas por su delegación; no obtiene acceso general a instancias, procesos, bandejas ajenas ni funciones administrativas.
10. **Auditoría dual:** Toda aprobación ejecutada por un sustituto debe registrar al titular original, al sustituto efectivo, fecha, decisión, referencia de delegación y la leyenda:
    > `Aprobado por [sustituto], en representación de [titular]`

---

## 3. Criterios de Aceptación

- [ ] Un titular puede delegar una tarea o programar una suplencia acotada a un sustituto sin el rol permanente del titular.
- [ ] El sustituto puede consultar y aprobar exclusivamente las tareas cubiertas por su delegación.
- [ ] El sustituto recibe denegación (`403`) al intentar aprobar tareas ajenas no delegadas.
- [ ] Una delegación vencida o revocada impide nuevas aprobaciones.
- [ ] Un usuario deshabilitado en IAM no puede ejercer la delegación.
- [ ] Si el titular pierde sus permisos/grupos de aprobación en IAM, el sustituto ya no puede aprobar en su representación.
- [ ] Un conflicto de segregación de funciones (SoD) bloquea la delegación o aprobación.
- [ ] El intento de subdelegación por parte del sustituto es rechazado (`403`).
- [ ] La auditoría registra `Aprobado por [sustituto], en representación de [titular]` junto con titular original y sustituto efectivo.
