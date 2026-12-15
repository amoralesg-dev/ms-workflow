package com.rassini.workflow;

import com.rassini.workflow.dto.*;
import com.rassini.workflow.entity.WorkflowApproverSubstitution;
import com.rassini.workflow.exception.BusinessException;
import com.rassini.workflow.repository.WorkflowApproverSubstitutionRepository;
import com.rassini.workflow.service.WorkflowEngineService;
import com.rassini.workflow.service.WorkflowSubstitutionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class WorkflowSubstitutionIntegrationTest {

    @Autowired
    private WorkflowSubstitutionService substitutionService;

    @Autowired
    private WorkflowEngineService workflowService;

    @Autowired
    private WorkflowApproverSubstitutionRepository substitutionRepository;

    @Autowired
    private MockMvc mockMvc;

    private static final String APP = "POLIZA_ELECTRONICA";
    private static final String KEY = "DEMO_SOLICITUD_DOS_PASOS";
    private static final String SOL = "s2_solicitante";
    private static final Set<String> ROLES_SOL = Set.of("POLIZA_EV_REQUISICION_CREAR", "WORKFLOW_TAREA_COMPLETAR");
    private static final Set<String> ROLES_AUT = Set.of("POLIZA_EV_AUT_JEFE_CC", "WORKFLOW_TAREA_COMPLETAR");

    @Test
    void suplenciaProgramada_asignaAutomaticamenteYAprobadorSustitutoAprueba() {
        String titular = "titular_s0210_a";
        String sustituto = "sustituto_s0210_a";

        WorkflowApproverSubstitutionDTO sub = substitutionService.createSubstitution(CreateSubstitutionRequest.builder()
                .substituteUsername(sustituto)
                .startsAt(LocalDateTime.now().minusMinutes(5))
                .endsAt(LocalDateTime.now().plusHours(4))
                .reason("Vacaciones programadas")
                .applicationCode(APP)
                .processDefinitionKey(KEY)
                .build(), titular);
        assertEquals("ACTIVE", sub.getStatus());

        // Iniciar instancia con titular nominal en variable genérica nominalApprover
        StartWorkflowInstanceRequest req = StartWorkflowInstanceRequest.builder()
                .applicationCode(APP)
                .processDefinitionKey(KEY)
                .businessKey("SUB-AUTO-001")
                .businessEntityType("DEMO_SUB")
                .businessEntityId("SUB-001")
                .costCenterCode("9079")
                .variables(Map.of("nominalApprover", titular))
                .build();
        WorkflowInstanceDTO inst = workflowService.startInstance(req, SOL);

        // Solicitante completa captura -> nueva tarea de aprobación se asigna automáticamente al sustituto
        CompleteWorkflowTaskRequest c1 = new CompleteWorkflowTaskRequest();
        c1.setAction("COMPLETE");
        WorkflowInstanceDTO atAut = workflowService.completeTask(
                inst.getActiveTasks().get(0).getTaskId(), c1, SOL, ROLES_SOL);

        WorkflowTaskDTO autTask = atAut.getActiveTasks().get(0);
        assertEquals(sustituto, autTask.getAssignee(), "La tarea debe asignarse automáticamente al sustituto");

        // Sustituto ve la tarea en sus tareas recibidas por suplencia y aprueba con su propia identidad
        List<WorkflowTaskDelegationDTO> received = substitutionService.getTasksReceivedBySubstitution(sustituto);
        assertTrue(received.stream().anyMatch(d -> autTask.getTaskId().equals(d.getTaskId()) && titular.equals(d.getOriginalOwner())));

        CompleteWorkflowTaskRequest appReq = new CompleteWorkflowTaskRequest();
        appReq.setAction("APPROVE");
        appReq.setComment("Aprobado por sustituto programado");
        WorkflowInstanceDTO finished = workflowService.completeTask(autTask.getTaskId(), appReq, sustituto, ROLES_AUT);
        assertEquals("COMPLETED", finished.getStatus());

        // Cancelar para no interferir con otras pruebas
        substitutionService.cancelSubstitution(sub.getId(), CancelSubstitutionRequest.builder().reason("Fin prueba").build(), titular);
    }

    @Test
    void tareaSoloCandidateGroups_sinTitularNominal_noSeRedirigeIndiscriminadamente() {
        StartWorkflowInstanceRequest req = StartWorkflowInstanceRequest.builder()
                .applicationCode(APP)
                .processDefinitionKey(KEY)
                .businessKey("SUB-GROUP-001")
                .businessEntityType("DEMO_SUB")
                .businessEntityId("SUB-GRP-001")
                .costCenterCode("9079")
                .build();
        WorkflowInstanceDTO inst = workflowService.startInstance(req, SOL);
        CompleteWorkflowTaskRequest c1 = new CompleteWorkflowTaskRequest();
        c1.setAction("COMPLETE");
        WorkflowInstanceDTO atAut = workflowService.completeTask(
                inst.getActiveTasks().get(0).getTaskId(), c1, SOL, ROLES_SOL);

        assertNull(atAut.getActiveTasks().get(0).getAssignee(),
                "Una tarea solo de candidateGroups sin titular nominal debe conservar asignación de grupo");
    }

    @Test
    void prevencionCiclos_vencimientoYCancelacionAnticipada() {
        String u1 = "titular_ciclo_1";
        String u2 = "titular_ciclo_2";

        // Regla funcional aprobada: rechazar delegaciones programadas globales sin applicationCode
        assertThrows(BusinessException.class, () ->
                substitutionService.createSubstitution(CreateSubstitutionRequest.builder()
                        .substituteUsername(u2)
                        .startsAt(LocalDateTime.now().plusHours(1))
                        .endsAt(LocalDateTime.now().plusHours(5))
                        .reason("Delegación global prohibida")
                        .build(), u1));

        WorkflowApproverSubstitutionDTO s1 = substitutionService.createSubstitution(CreateSubstitutionRequest.builder()
                .substituteUsername(u2)
                .applicationCode(APP)
                .startsAt(LocalDateTime.now().plusHours(1))
                .endsAt(LocalDateTime.now().plusHours(5))
                .reason("Viaje de trabajo")
                .build(), u1);
        assertEquals("SCHEDULED", s1.getStatus());

        // Suplencia cruzada/cíclica u2 -> u1 debe rechazarse
        assertThrows(BusinessException.class, () ->
                substitutionService.createSubstitution(CreateSubstitutionRequest.builder()
                        .substituteUsername(u1)
                        .applicationCode(APP)
                        .startsAt(LocalDateTime.now().plusHours(1))
                        .endsAt(LocalDateTime.now().plusHours(5))
                        .reason("Ciclo prohibido")
                        .build(), u2));

        // Cancelación anticipada
        WorkflowApproverSubstitutionDTO cancelled = substitutionService.cancelSubstitution(
                s1.getId(), CancelSubstitutionRequest.builder().reason("Viaje cancelado").build(), u1);
        assertEquals("CANCELLED", cancelled.getStatus());

        // Expiración automática al consultar tras endsAt
        WorkflowApproverSubstitutionDTO s2 = substitutionService.createSubstitution(CreateSubstitutionRequest.builder()
                .substituteUsername(u2)
                .applicationCode(APP)
                .startsAt(LocalDateTime.now().minusHours(2))
                .endsAt(LocalDateTime.now().plusMinutes(10))
                .reason("Suplencia corta")
                .build(), u1);
        WorkflowApproverSubstitution entity = substitutionRepository.findById(s2.getId()).orElseThrow();
        entity.setEndsAt(LocalDateTime.now().minusMinutes(1));
        substitutionRepository.saveAndFlush(entity);

        assertNull(substitutionService.getMyActiveSubstitution(u1, APP, KEY));
        assertEquals("EXPIRED", substitutionRepository.findById(s2.getId()).orElseThrow().getStatus());
    }

    @Test
    @WithMockUser(username = "s2_autorizador_cc", authorities = {"WORKFLOW_TAREA_COMPLETAR", "POLIZA_EV_AUT_JEFE_CC"})
    void aprobadorNormalSinWorkflowAdmin_puedeConfigurarYConsultarSusSuplenciasPorApi() throws Exception {
        String body = """
                {
                  "substituteUsername": "s2_suplente_api",
                  "startsAt": "2026-12-20T09:00:00",
                  "endsAt": "2026-12-25T18:00:00",
                  "reason": "Vacaciones dic 2026",
                  "applicationCode": "POLIZA_ELECTRONICA",
                  "includePendingTasks": false
                }
                """;
        mockMvc.perform(post("/api/v1/workflows/substitutions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.titularUsername").value("s2_autorizador_cc"))
                .andExpect(jsonPath("$.status").value("SCHEDULED"));

        mockMvc.perform(get("/api/v1/workflows/substitutions/my"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].substituteUsername").value("s2_suplente_api"));
    }

    @Test
    void reversionAlTitular_trasVencimientoCancelacionIdempotenciaYAislamientoDeDelegacionPuntual() {
        String titular = "titular_rev_cc";
        String suplente = "suplente_rev_sin_rol";
        Set<String> rolesSuplente = Set.of("POLIZA_EV_COMPRADOR", "WORKFLOW_TAREA_COMPLETAR");

        // 1. Delegación puntual independiente (S02-09) NO vinculada a suplencia programada
        WorkflowInstanceDTO instPuntual = workflowService.startInstance(StartWorkflowInstanceRequest.builder()
                .applicationCode(APP).processDefinitionKey(KEY).businessKey("SUB-REV-PUNTUAL")
                .businessEntityType("DEMO_SUB").businessEntityId("SUB-REV-PUNTUAL").costCenterCode("9079")
                .build(), SOL);
        CompleteWorkflowTaskRequest c0 = new CompleteWorkflowTaskRequest();
        c0.setAction("COMPLETE");
        String taskPuntualId = workflowService.completeTask(instPuntual.getActiveTasks().get(0).getTaskId(), c0, SOL, ROLES_SOL)
                .getActiveTasks().get(0).getTaskId();
        workflowService.delegateTask(taskPuntualId, com.rassini.workflow.dto.DelegateWorkflowTaskRequest.builder()
                .delegateUsername(suplente)
                .reason("Delegación puntual independiente")
                .build(), titular, ROLES_AUT);

        // 2. Suplencia programada activa -> genera 2 tareas (una se completa, otra queda pendiente al vencer)
        WorkflowApproverSubstitutionDTO subExp = substitutionService.createSubstitution(CreateSubstitutionRequest.builder()
                .substituteUsername(suplente)
                .applicationCode(APP)
                .processDefinitionKey(KEY)
                .startsAt(LocalDateTime.now().minusMinutes(5))
                .endsAt(LocalDateTime.now().plusHours(1))
                .reason("Vacaciones prueba vencimiento")
                .includePendingTasks(false)
                .build(), titular);

        WorkflowInstanceDTO instComp = workflowService.startInstance(StartWorkflowInstanceRequest.builder()
                .applicationCode(APP).processDefinitionKey(KEY).businessKey("SUB-REV-COMP")
                .businessEntityType("DEMO_SUB").businessEntityId("SUB-REV-COMP").costCenterCode("9079")
                .variables(java.util.Map.of("nominalApprover", titular))
                .build(), SOL);
        String taskCompId = workflowService.completeTask(instComp.getActiveTasks().get(0).getTaskId(), c0, SOL, ROLES_SOL)
                .getActiveTasks().get(0).getTaskId();
        CompleteWorkflowTaskRequest approveReq = new CompleteWorkflowTaskRequest();
        approveReq.setAction("APPROVE");
        approveReq.setComment("Aprobada antes de vencer");
        workflowService.completeTask(taskCompId, approveReq, suplente, rolesSuplente);

        WorkflowInstanceDTO instExp = workflowService.startInstance(StartWorkflowInstanceRequest.builder()
                .applicationCode(APP).processDefinitionKey(KEY).businessKey("SUB-REV-EXP")
                .businessEntityType("DEMO_SUB").businessEntityId("SUB-REV-EXP").costCenterCode("9079")
                .variables(java.util.Map.of("nominalApprover", titular))
                .build(), SOL);
        String taskExpId = workflowService.completeTask(instExp.getActiveTasks().get(0).getTaskId(), c0, SOL, ROLES_SOL)
                .getActiveTasks().get(0).getTaskId();

        // Suplente ve la tarea pendiente mientras la suplencia está activa
        assertTrue(workflowService.getMyTasks(suplente, rolesSuplente, null, APP)
                .stream().anyMatch(t -> taskExpId.equals(t.getTaskId())));

        // Forzar vencimiento y ejecutar recuperación (también respaldada en getMyTasks)
        WorkflowApproverSubstitution subExpEntity = substitutionRepository.findById(subExp.getId()).orElseThrow();
        subExpEntity.setEndsAt(LocalDateTime.now().minusSeconds(5));
        substitutionRepository.saveAndFlush(subExpEntity);

        // Titular recupera la tarea pendiente al consultar su bandeja; suplente la pierde
        var titularInbox = workflowService.getMyTasks(titular, ROLES_AUT, null, APP);
        assertTrue(titularInbox.stream().anyMatch(t -> taskExpId.equals(t.getTaskId()) && titular.equals(t.getAssignee())));
        var suplenteInbox = workflowService.getMyTasks(suplente, rolesSuplente, null, APP);
        assertTrue(suplenteInbox.stream().noneMatch(t -> taskExpId.equals(t.getTaskId())));

        // Suplente pierde autorización tras vencer
        assertThrows(org.springframework.security.access.AccessDeniedException.class, () ->
                workflowService.completeTask(taskExpId, approveReq, suplente, rolesSuplente));

        // Delegación puntual independiente NO fue revertida
        assertTrue(suplenteInbox.stream().anyMatch(t -> taskPuntualId.equals(t.getTaskId())));

        // Idempotencia: repetir barrido no duplica reversiones
        assertEquals(0, substitutionService.processExpiredSubstitutionsAndDelegations());

        // 3. Cancelación anticipada revierte tarea pendiente al titular inmediatamente
        WorkflowApproverSubstitutionDTO subCancel = substitutionService.createSubstitution(CreateSubstitutionRequest.builder()
                .substituteUsername(suplente)
                .applicationCode(APP)
                .processDefinitionKey(KEY)
                .startsAt(LocalDateTime.now().minusMinutes(5))
                .endsAt(LocalDateTime.now().plusHours(2))
                .reason("Viaje cancelado")
                .includePendingTasks(false)
                .build(), titular);

        WorkflowInstanceDTO instCancel = workflowService.startInstance(StartWorkflowInstanceRequest.builder()
                .applicationCode(APP).processDefinitionKey(KEY).businessKey("SUB-REV-CANCEL")
                .businessEntityType("DEMO_SUB").businessEntityId("SUB-REV-CANCEL").costCenterCode("9079")
                .variables(java.util.Map.of("nominalApprover", titular))
                .build(), SOL);
        String taskCancelId = workflowService.completeTask(instCancel.getActiveTasks().get(0).getTaskId(), c0, SOL, ROLES_SOL)
                .getActiveTasks().get(0).getTaskId();

        substitutionService.cancelSubstitution(subCancel.getId(),
                CancelSubstitutionRequest.builder().reason("Regreso anticipado").build(), titular);

        var titularAfterCancel = workflowService.getMyTasks(titular, ROLES_AUT, null, APP);
        assertTrue(titularAfterCancel.stream().anyMatch(t -> taskCancelId.equals(t.getTaskId()) && titular.equals(t.getAssignee())));
        assertTrue(workflowService.getMyTasks(suplente, rolesSuplente, null, APP)
                .stream().noneMatch(t -> taskCancelId.equals(t.getTaskId())));
    }
}
