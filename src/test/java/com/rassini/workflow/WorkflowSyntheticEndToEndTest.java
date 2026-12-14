package com.rassini.workflow;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rassini.workflow.dto.CompleteWorkflowTaskRequest;
import com.rassini.workflow.dto.StartWorkflowInstanceRequest;
import com.rassini.workflow.dto.WorkflowInstanceDTO;
import com.rassini.workflow.dto.WorkflowNotificationDTO;
import com.rassini.workflow.dto.WorkflowTaskSummaryDTO;
import com.rassini.workflow.entity.WorkflowAppRegistry;
import com.rassini.workflow.entity.WorkflowNotification;
import com.rassini.workflow.repository.WorkflowAppRegistryRepository;
import com.rassini.workflow.repository.WorkflowNotificationRepository;
import com.rassini.workflow.repository.WorkflowTaskActionLogRepository;
import com.rassini.workflow.service.WorkflowEngineService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class WorkflowSyntheticEndToEndTest {

    private static final String APP_CH = "APP_CAPITAL_HUMANO_SYN";
    private static final String APP_FIN = "APP_FINANZAS_SYN";
    private static final String PROC_KEY = "SOLICITUD_VACACIONES_TEST";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private WorkflowEngineService workflowService;

    @Autowired
    private WorkflowAppRegistryRepository appRegistryRepository;

    @Autowired
    private WorkflowNotificationRepository notificationRepository;

    @Autowired
    private WorkflowTaskActionLogRepository taskActionLogRepository;

    @BeforeEach
    void registerSyntheticAppsInTestDbOnly() {
        ensureAppRegistered(APP_CH, "Capital Humano Sintetico S02-06", PROC_KEY, "SYN_VAC_");
        ensureAppRegistered(APP_FIN, "Finanzas Sintetico S02-06", PROC_KEY, "SYN_FIN_");
    }

    private void ensureAppRegistered(String appCode, String appName, String processKey, String permissionPrefix) {
        if (appRegistryRepository.findByApplicationCodeAndActiveTrue(appCode).isEmpty()) {
            appRegistryRepository.save(WorkflowAppRegistry.builder()
                    .applicationCode(appCode)
                    .applicationName(appName)
                    .allowedProcessKeys(processKey)
                    .permissionPrefix(permissionPrefix)
                    .active(true)
                    .createdAt(java.time.LocalDateTime.now())
                    .build());
        }
    }

    @Test
    void faseB_motorGenerico_approveRejectReturn_variablesEstandar_yProteccionManipulacion() throws Exception {
        String corrId = "corr-s0206-" + UUID.randomUUID();

        var solicitanteJwt = SecurityMockMvcRequestPostProcessors.jwt()
                .jwt(j -> j.subject("solicitante.vac"))
                .authorities(
                        new SimpleGrantedAuthority("WORKFLOW_INSTANCIA_VER"),
                        new SimpleGrantedAuthority("WORKFLOW_INSTANCIA_INICIAR"),
                        new SimpleGrantedAuthority("WORKFLOW_TAREA_VER"),
                        new SimpleGrantedAuthority("WORKFLOW_TAREA_COMPLETAR"),
                        new SimpleGrantedAuthority("SYN_VAC_SOLICITANTE"));

        var jefeJwt = SecurityMockMvcRequestPostProcessors.jwt()
                .jwt(j -> j.subject("jefe.vac"))
                .authorities(
                        new SimpleGrantedAuthority("WORKFLOW_INSTANCIA_VER"),
                        new SimpleGrantedAuthority("WORKFLOW_TAREA_VER"),
                        new SimpleGrantedAuthority("WORKFLOW_TAREA_COMPLETAR"),
                        new SimpleGrantedAuthority("SYN_VAC_AUT_JEFE"));

        // 1. Consulta de definiciones BPMN para la app sintetica
        MvcResult defRes = mockMvc.perform(get("/api/v1/workflows/definitions")
                        .param("applicationCode", APP_CH)
                        .with(solicitanteJwt))
                .andExpect(status().isOk())
                .andReturn();
        assertTrue(defRes.getResponse().getContentAsString().contains(PROC_KEY));

        // 2. Inicio de instancia mediante API REST con X-Correlation-Id
        String startPayload = objectMapper.writeValueAsString(Map.of(
                "applicationCode", APP_CH,
                "processDefinitionKey", PROC_KEY,
                "businessKey", "VAC-SYN-001",
                "businessEntityType", "VACACIONES",
                "businessEntityId", "1001"
        ));

        MvcResult startRes = mockMvc.perform(post("/api/v1/workflows/instances")
                        .header("X-Correlation-Id", corrId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(startPayload)
                        .with(solicitanteJwt))
                .andExpect(status().isCreated())
                .andExpect(header().string("X-Correlation-Id", corrId))
                .andReturn();

        JsonNode instNode = objectMapper.readTree(startRes.getResponse().getContentAsString());
        String instanceId = instNode.get("processInstanceId").asText();
        String capturaTaskId = instNode.get("activeTasks").get(0).get("taskId").asText();
        assertEquals("ut_captura_solicitud", instNode.get("activeTasks").get(0).get("taskDefinitionKey").asText());

        // 3. Solicitante completa captura -> pasa a ut_aprobacion_jefe
        MvcResult comp1 = mockMvc.perform(post("/api/v1/workflows/tasks/{id}/complete", capturaTaskId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("action", "COMPLETE", "comment", "Envio inicial")))
                        .with(solicitanteJwt))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode afterCaptura = objectMapper.readTree(comp1.getResponse().getContentAsString());
        String aprobTaskId = afterCaptura.get("activeTasks").get(0).get("taskId").asText();
        assertEquals("ut_aprobacion_jefe", afterCaptura.get("activeTasks").get(0).get("taskDefinitionKey").asText());

        // 4. Comentario obligatorio para REJECT y RETURN
        mockMvc.perform(post("/api/v1/workflows/tasks/{id}/complete", aprobTaskId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("action", "REJECT")))
                        .with(jefeJwt))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/v1/workflows/tasks/{id}/complete", aprobTaskId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("action", "RETURN", "comment", "   ")))
                        .with(jefeJwt))
                .andExpect(status().isBadRequest());

        // 5 y 6. Prevencion de manipulacion de variables de transicion por el cliente:
        // aunque el cliente envie variables.approved=true con action=RETURN, el motor sobrescribe
        // determinísticamente approved=false y lastAction=RETURN, devolviendo a ut_captura_solicitud
        MvcResult retRes = mockMvc.perform(post("/api/v1/workflows/tasks/{id}/complete", aprobTaskId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "action", "RETURN",
                                "comment", "Corregir fechas",
                                "variables", Map.of("approved", true, "lastAction", "APPROVE")
                        )))
                        .with(jefeJwt))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode afterReturn = objectMapper.readTree(retRes.getResponse().getContentAsString());
        assertEquals("ACTIVE", afterReturn.get("status").asText(), "No debe permitir aprobar mediante manipulacion de variables");
        assertEquals("ut_captura_solicitud", afterReturn.get("activeTasks").get(0).get("taskDefinitionKey").asText());
        assertEquals(false, afterReturn.get("variables").get("approved").asBoolean());
        assertEquals("RETURN", afterReturn.get("variables").get("lastAction").asText());
        assertEquals("jefe.vac", afterReturn.get("variables").get("lastPerformedBy").asText());
        String captura2TaskId = afterReturn.get("activeTasks").get(0).get("taskId").asText();

        List<WorkflowNotification> returnNotifs = notificationRepository.findByProcessInstanceIdOrderByCreatedAtDesc(instanceId);
        assertTrue(returnNotifs.stream().anyMatch(n -> "TASK_RETURNED".equals(n.getEventType())));

        // 7. Reenvio del solicitante -> claim por jefe -> APPROVE -> COMPLETED + PROCESS_COMPLETED
        MvcResult comp2 = mockMvc.perform(post("/api/v1/workflows/tasks/{id}/complete", captura2TaskId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("action", "COMPLETE", "comment", "Fechas corregidas")))
                        .with(solicitanteJwt))
                .andExpect(status().isOk())
                .andReturn();
        String aprob2TaskId = objectMapper.readTree(comp2.getResponse().getContentAsString())
                .get("activeTasks").get(0).get("taskId").asText();

        mockMvc.perform(post("/api/v1/workflows/tasks/{id}/claim", aprob2TaskId)
                        .with(jefeJwt))
                .andExpect(status().isOk());

        MvcResult appRes = mockMvc.perform(post("/api/v1/workflows/tasks/{id}/complete", aprob2TaskId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("action", "APPROVE", "comment", "Aprobado OK")))
                        .with(jefeJwt))
                .andExpect(status().isOk())
                .andReturn();
        assertEquals("COMPLETED", objectMapper.readTree(appRes.getResponse().getContentAsString()).get("status").asText());

        // 8. Historial completo, XML y diagrama BPMN-DI
        mockMvc.perform(get("/api/v1/workflows/instances/{id}/history", instanceId).with(jefeJwt))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/workflows/instances/{id}/xml", instanceId).with(jefeJwt))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/workflows/instances/{id}/diagram", instanceId).with(jefeJwt))
                .andExpect(status().isOk());

        List<WorkflowNotification> finalNotifs = notificationRepository.findByProcessInstanceIdOrderByCreatedAtDesc(instanceId);
        assertTrue(finalNotifs.stream().anyMatch(n -> "PROCESS_COMPLETED".equals(n.getEventType())));

        // 9. Ruta REJECT en segunda instancia -> finaliza en end_rechazado y genera TASK_REJECTED
        WorkflowInstanceDTO instRej = workflowService.startInstance(
                StartWorkflowInstanceRequest.builder()
                        .applicationCode(APP_CH)
                        .processDefinitionKey(PROC_KEY)
                        .businessKey("VAC-SYN-002")
                        .businessEntityType("VACACIONES")
                        .businessEntityId("1002")
                        .build(),
                "solicitante.vac");
        WorkflowInstanceDTO afterCapRej = workflowService.completeTask(
                instRej.getActiveTasks().get(0).getTaskId(),
                CompleteWorkflowTaskRequest.builder().action("COMPLETE").comment("Envio").variables(Map.of()).build(),
                "solicitante.vac",
                Set.of("SYN_VAC_SOLICITANTE"));
        WorkflowInstanceDTO rejected = workflowService.completeTask(
                afterCapRej.getActiveTasks().get(0).getTaskId(),
                CompleteWorkflowTaskRequest.builder().action("REJECT").comment("Sin saldo de dias").variables(Map.of()).build(),
                "jefe.vac",
                Set.of("SYN_VAC_AUT_JEFE"));
        assertEquals("COMPLETED", rejected.getStatus());
        List<WorkflowNotification> rejNotifs = notificationRepository.findByProcessInstanceIdOrderByCreatedAtDesc(instRej.getProcessInstanceId());
        assertTrue(rejNotifs.stream().anyMatch(n -> "TASK_REJECTED".equals(n.getEventType())));
    }

    @Test
    void faseC_seguridadCorporativa_dosAppsSinteticas_idor_requestedBySinPermiso_yAdmin() throws Exception {
        WorkflowInstanceDTO instCh = workflowService.startInstance(
                StartWorkflowInstanceRequest.builder()
                        .applicationCode(APP_CH)
                        .processDefinitionKey(PROC_KEY)
                        .businessKey("SEC-CH-001")
                        .businessEntityType("VACACIONES")
                        .businessEntityId("2001")
                        .build(),
                "solicitante.ch");

        String chInstanceId = instCh.getProcessInstanceId();
        String chTaskId = instCh.getActiveTasks().get(0).getTaskId();

        // 1. Usuario de APP_FINANZAS_SYN NO puede acceder a instancia, historial, XML, diagrama ni tarea de APP_CAPITAL_HUMANO_SYN
        var finUserJwt = SecurityMockMvcRequestPostProcessors.jwt()
                .jwt(j -> j.subject("usuario.fin"))
                .authorities(new SimpleGrantedAuthority("SYN_FIN_SOLICITANTE"));

        mockMvc.perform(get("/api/v1/workflows/instances/{id}", chInstanceId).with(finUserJwt))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/workflows/instances/{id}/history", chInstanceId).with(finUserJwt))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/workflows/instances/{id}/xml", chInstanceId).with(finUserJwt))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/workflows/instances/{id}/diagram", chInstanceId).with(finUserJwt))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/workflows/tasks/{id}", chTaskId).with(finUserJwt))
                .andExpect(status().isForbidden());

        // 2. Usuario sin permisos -> 403
        mockMvc.perform(get("/api/v1/workflows/instances/{id}", chInstanceId)
                        .with(SecurityMockMvcRequestPostProcessors.jwt()
                                .jwt(j -> j.subject("usuario.sin.permisos"))))
                .andExpect(status().isForbidden());

        // 3. requestedBy que perdio permisos vigentes sobre APP_CH -> 403
        mockMvc.perform(get("/api/v1/workflows/instances/{id}", chInstanceId)
                        .with(SecurityMockMvcRequestPostProcessors.jwt()
                                .jwt(j -> j.subject("solicitante.ch"))
                                .authorities(new SimpleGrantedAuthority("SYN_FIN_SOLICITANTE"))))
                .andExpect(status().isForbidden());

        // 4. Intento de escalamiento por headers X-Acting-* con usuario sin permisos -> ignorado / 403
        mockMvc.perform(get("/api/v1/workflows/instances/{id}", chInstanceId)
                        .header("X-Acting-User", "admin")
                        .header("X-Acting-Roles", "WORKFLOW_ADMIN,ROLE_ADMIN")
                        .with(finUserJwt))
                .andExpect(status().isForbidden());

        // 5. WORKFLOW_ADMIN puede auditar instancias entre aplicaciones -> 200 OK
        mockMvc.perform(get("/api/v1/workflows/instances/{id}", chInstanceId)
                        .with(SecurityMockMvcRequestPostProcessors.jwt()
                                .jwt(j -> j.subject("auditor.wf"))
                                .authorities(
                                        new SimpleGrantedAuthority("ROLE_ADMIN"),
                                        new SimpleGrantedAuthority("WORKFLOW_ADMIN"),
                                        new SimpleGrantedAuthority("WORKFLOW_INSTANCIA_VER"))))
                .andExpect(status().isOk());
    }

    @Test
    void faseD_notificaciones_gruposCompartidos_lecturaIndependiente_claimYAislamiento() {
        WorkflowInstanceDTO inst = workflowService.startInstance(
                StartWorkflowInstanceRequest.builder()
                        .applicationCode(APP_CH)
                        .processDefinitionKey(PROC_KEY)
                        .businessKey("NOTIF-SYN-001")
                        .businessEntityType("VACACIONES")
                        .businessEntityId("3001")
                        .build(),
                "solicitante.notif");

        WorkflowInstanceDTO atApproval = workflowService.completeTask(
                inst.getActiveTasks().get(0).getTaskId(),
                CompleteWorkflowTaskRequest.builder().action("COMPLETE").comment("Para aprobacion").variables(Map.of()).build(),
                "solicitante.notif",
                Set.of("SYN_VAC_SOLICITANTE"));

        String approvalTaskId = atApproval.getActiveTasks().get(0).getTaskId();
        Set<String> groupAuth = Set.of("SYN_VAC_AUT_JEFE");

        // Ambos jefes ven la notificacion y la tarea pendiente
        WorkflowTaskSummaryDTO sumJefe1Before = workflowService.getMyTasksSummary("jefe.uno", groupAuth, null);
        WorkflowTaskSummaryDTO sumJefe2Before = workflowService.getMyTasksSummary("jefe.dos", groupAuth, null);
        assertTrue(sumJefe1Before.getUnreadNotifications() >= 1);
        assertTrue(sumJefe2Before.getUnreadNotifications() >= 1);
        assertTrue(sumJefe1Before.getTotalPendingTasks() >= 1);
        assertTrue(sumJefe2Before.getTotalPendingTasks() >= 1);

        List<WorkflowNotificationDTO> notifsJefe1 = workflowService.getMyNotifications("jefe.uno", groupAuth, true, APP_CH, 0, 50);
        Long targetNotifId = notifsJefe1.stream()
                .filter(n -> approvalTaskId.equals(n.getTaskId()))
                .map(WorkflowNotificationDTO::getId)
                .findFirst()
                .orElseThrow();

        // Lectura idempotente de jefe.uno NO afecta a jefe.dos
        workflowService.markNotificationAsRead(targetNotifId, "jefe.uno", groupAuth);
        workflowService.markNotificationAsRead(targetNotifId, "jefe.uno", groupAuth);

        List<WorkflowNotificationDTO> unreadJefe1After = workflowService.getMyNotifications("jefe.uno", groupAuth, true, APP_CH, 0, 50);
        List<WorkflowNotificationDTO> unreadJefe2After = workflowService.getMyNotifications("jefe.dos", groupAuth, true, APP_CH, 0, 50);
        assertTrue(unreadJefe1After.stream().noneMatch(n -> targetNotifId.equals(n.getId())));
        assertTrue(unreadJefe2After.stream().anyMatch(n -> targetNotifId.equals(n.getId())));

        // Cuando jefe.uno reclama la tarea, jefe.dos deja de verla como accionable en my-tasks
        workflowService.claimTask(approvalTaskId, "jefe.uno", groupAuth);
        boolean visibleParaJefe2 = workflowService.getMyTasks("jefe.dos", groupAuth, null, APP_CH).stream()
                .anyMatch(t -> approvalTaskId.equals(t.getTaskId()));
        assertFalse(visibleParaJefe2, "Una tarea reclamada por otro usuario no debe aparecer como accionable");

        // Aislamiento de notificaciones entre aplicaciones
        List<WorkflowNotificationDTO> notifsFin = workflowService.getMyNotifications("usuario.fin", Set.of("SYN_FIN_SOLICITANTE"), false, APP_FIN, 0, 50);
        assertTrue(notifsFin.stream().noneMatch(n -> APP_CH.equals(n.getApplicationCode())));
    }

    @Test
    void faseE_concurrencia_rejectVsReturn_yEstadoFinalPersistidoSinDuplicados() throws Exception {
        WorkflowInstanceDTO inst = workflowService.startInstance(
                StartWorkflowInstanceRequest.builder()
                        .applicationCode(APP_CH)
                        .processDefinitionKey(PROC_KEY)
                        .businessKey("CONC-SYN-001")
                        .businessEntityType("VACACIONES")
                        .businessEntityId("4001")
                        .build(),
                "solicitante.conc");

        WorkflowInstanceDTO atApproval = workflowService.completeTask(
                inst.getActiveTasks().get(0).getTaskId(),
                CompleteWorkflowTaskRequest.builder().action("COMPLETE").comment("Envio concurrencia").variables(Map.of()).build(),
                "solicitante.conc",
                Set.of("SYN_VAC_SOLICITANTE"));

        String approvalTaskId = atApproval.getActiveTasks().get(0).getTaskId();
        Set<String> groupAuth = Set.of("SYN_VAC_AUT_JEFE");

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger successes = new AtomicInteger(0);
        AtomicInteger failures = new AtomicInteger(0);

        List<Future<?>> futures = new ArrayList<>();
        futures.add(pool.submit(() -> {
            ready.countDown();
            try {
                start.await();
                workflowService.completeTask(
                        approvalTaskId,
                        CompleteWorkflowTaskRequest.builder().action("REJECT").comment("Rechazo concurrente").variables(Map.of()).build(),
                        "jefe.conc.1",
                        groupAuth);
                successes.incrementAndGet();
            } catch (Exception ex) {
                failures.incrementAndGet();
            }
        }));
        futures.add(pool.submit(() -> {
            ready.countDown();
            try {
                start.await();
                workflowService.completeTask(
                        approvalTaskId,
                        CompleteWorkflowTaskRequest.builder().action("RETURN").comment("Devolucion concurrente").variables(Map.of()).build(),
                        "jefe.conc.2",
                        groupAuth);
                successes.incrementAndGet();
            } catch (Exception ex) {
                failures.incrementAndGet();
            }
        }));

        ready.await();
        start.countDown();
        for (Future<?> f : futures) {
            f.get();
        }
        pool.shutdown();

        assertEquals(1, successes.get(), "Exactamente una decision concurrente (REJECT vs RETURN) debe ganar");
        assertEquals(1, failures.get(), "La decision perdedora debe fallar controladamente");

        // Verificar estado final persistido en workflow_task_action_log: solo 1 registro para approvalTaskId
        long persistedDecisions = taskActionLogRepository
                .findByProcessInstanceIdOrderByCreatedAtAsc(inst.getProcessInstanceId())
                .stream()
                .filter(h -> approvalTaskId.equals(h.getTaskId()))
                .count();
        assertEquals(1, persistedDecisions, "No deben persistirse decisiones duplicadas en workflow_task_action_log");
    }
}
