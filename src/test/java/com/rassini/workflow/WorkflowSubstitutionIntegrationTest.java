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
}
