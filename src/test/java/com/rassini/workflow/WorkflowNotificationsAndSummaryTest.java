package com.rassini.workflow;

import com.rassini.workflow.dto.CompleteWorkflowTaskRequest;
import com.rassini.workflow.dto.StartWorkflowInstanceRequest;
import com.rassini.workflow.dto.WorkflowInstanceDTO;
import com.rassini.workflow.dto.WorkflowNotificationDTO;
import com.rassini.workflow.dto.WorkflowTaskDTO;
import com.rassini.workflow.dto.WorkflowTaskSummaryDTO;
import com.rassini.workflow.repository.WorkflowNotificationRepository;
import com.rassini.workflow.service.WorkflowEngineService;
import org.flowable.engine.RepositoryService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class WorkflowNotificationsAndSummaryTest {

    @Autowired
    private RepositoryService repositoryService;

    @Autowired
    private WorkflowEngineService workflowService;

    @Autowired
    private WorkflowNotificationRepository notificationRepository;

    @Autowired
    private MockMvc mockMvc;

    private static final String BPMN_NOTIF = """
            <?xml version="1.0" encoding="UTF-8"?>
            <definitions xmlns="http://www.omg.org/spec/BPMN/20100524/MODEL"
                         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
                         xmlns:flowable="http://flowable.org/bpmn"
                         targetNamespace="http://www.rassini.com/bpmn/ch">
                <process id="SOLICITUD_VACACIONES" name="Solicitud Vacaciones Notif" isExecutable="true">
                    <startEvent id="start_n"/>
                    <userTask id="ut_autorizacion_jefe_n" name="Autorización Jefe" flowable:candidateGroups="CH_NOTIF_AUT_JEFE"/>
                    <exclusiveGateway id="gw_n"/>
                    <userTask id="ut_corregir_n" name="Corregir" flowable:assignee="${requestedBy}" flowable:candidateGroups="CH_NOTIF_CREAR"/>
                    <endEvent id="end_n"/>
                    <sequenceFlow id="fn1" sourceRef="start_n" targetRef="ut_autorizacion_jefe_n"/>
                    <sequenceFlow id="fn2" sourceRef="ut_autorizacion_jefe_n" targetRef="gw_n"/>
                    <sequenceFlow id="fn_ok" sourceRef="gw_n" targetRef="end_n">
                        <conditionExpression xsi:type="tFormalExpression"><![CDATA[${approved == true}]]></conditionExpression>
                    </sequenceFlow>
                    <sequenceFlow id="fn_no" sourceRef="gw_n" targetRef="ut_corregir_n">
                        <conditionExpression xsi:type="tFormalExpression"><![CDATA[${approved == false}]]></conditionExpression>
                    </sequenceFlow>
                    <sequenceFlow id="fn_ret" sourceRef="ut_corregir_n" targetRef="ut_autorizacion_jefe_n"/>
                </process>
            </definitions>
            """;

    @Test
    void notificacionesReales_summaryPorApp_paginacion_lectura_rechazo_yFin() throws Exception {
        String depId = null;
        try {
            depId = repositoryService.createDeployment()
                    .name("test-notif-ch")
                    .addString("SOLICITUD_VACACIONES.bpmn20.xml", BPMN_NOTIF)
                    .deploy()
                    .getId();

            // 1. Iniciar instancia en CAPITAL_HUMANO (tarea sin assignee -> candidateGroup real CH_NOTIF_AUT_JEFE)
            WorkflowInstanceDTO inst = workflowService.startInstance(
                    StartWorkflowInstanceRequest.builder()
                            .applicationCode("CAPITAL_HUMANO")
                            .processDefinitionKey("SOLICITUD_VACACIONES")
                            .businessKey("VAC-NOTIF-01")
                            .businessEntityType("VACACIONES")
                            .businessEntityId("701")
                            .build(),
                    "solicitante.notif");

            String pid = inst.getProcessInstanceId();

            // Validar que la notificación usa el candidateGroup real CH_NOTIF_AUT_JEFE (NO ROLE_SOLICITANTE)
            List<WorkflowNotificationDTO> jefeNotifs = workflowService.getMyNotifications(
                    "jefe.notif", Set.of("CH_NOTIF_AUT_JEFE"), true, "CAPITAL_HUMANO", 0, 10);
            assertFalse(jefeNotifs.isEmpty());
            WorkflowNotificationDTO firstNotif = jefeNotifs.stream()
                    .filter(n -> pid.equals(n.getProcessInstanceId()))
                    .findFirst().orElseThrow();
            assertNull(firstNotif.getRecipientUser());
            assertEquals("CH_NOTIF_AUT_JEFE", firstNotif.getRecipientRole());
            assertEquals("TASK_ASSIGNED", firstNotif.getEventType());
            assertFalse(firstNotif.isReadFlag());

            // Validar deduplicación: solo 1 notificación TASK_ASSIGNED para esa tarea/rol
            long countForTask = notificationRepository.findByProcessInstanceIdOrderByCreatedAtDesc(pid).stream()
                    .filter(n -> "TASK_ASSIGNED".equals(n.getEventType()) && "CH_NOTIF_AUT_JEFE".equals(n.getRecipientRole()))
                    .count();
            assertEquals(1, countForTask);

            // 2. Validar aislamiento: otro usuario sin CH_NOTIF_AUT_JEFE no ve la tarea ni puede marcar la notificación como leída
            List<WorkflowTaskDTO> ajenoTasks = workflowService.getMyTasks("ajeno.user", Set.of("POLIZA_EV_REQUISICION_CREAR"), null, null);
            assertTrue(ajenoTasks.stream().noneMatch(t -> pid.equals(t.getProcessInstanceId())));

            var jwtAjeno = SecurityMockMvcRequestPostProcessors.jwt()
                    .jwt(j -> j.subject("ajeno.user"))
                    .authorities(new SimpleGrantedAuthority("WORKFLOW_TAREA_VER"), new SimpleGrantedAuthority("POLIZA_EV_REQUISICION_CREAR"));
            mockMvc.perform(patch("/api/v1/workflows/notifications/{id}/read", firstNotif.getId()).with(jwtAjeno))
                    .andExpect(status().isForbidden());

            // 3. Validar summary vía MockMvc para Usuario A (jefe.notif) y Usuario B (jefe.segundo) del mismo candidateGroup
            var jwtJefeA = SecurityMockMvcRequestPostProcessors.jwt()
                    .jwt(j -> j.subject("jefe.notif"))
                    .authorities(new SimpleGrantedAuthority("WORKFLOW_TAREA_VER"), new SimpleGrantedAuthority("CH_NOTIF_AUT_JEFE"));
            var jwtJefeB = SecurityMockMvcRequestPostProcessors.jwt()
                    .jwt(j -> j.subject("jefe.segundo"))
                    .authorities(new SimpleGrantedAuthority("WORKFLOW_TAREA_VER"), new SimpleGrantedAuthority("CH_NOTIF_AUT_JEFE"));

            mockMvc.perform(get("/api/v1/workflows/tasks/my-tasks/summary").with(jwtJefeA))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalPendingTasks").value(1))
                    .andExpect(jsonPath("$.unreadNotifications").value(1))
                    .andExpect(jsonPath("$.byApplication[0].applicationCode").value("CAPITAL_HUMANO"));
            mockMvc.perform(get("/api/v1/workflows/tasks/my-tasks/summary").with(jwtJefeB))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalPendingTasks").value(1))
                    .andExpect(jsonPath("$.unreadNotifications").value(1));

            // 4. Usuario A marca notificación compartida como leída dos veces (idempotente); Usuario B sigue viéndola NO leída
            mockMvc.perform(patch("/api/v1/workflows/notifications/{id}/read", firstNotif.getId()).with(jwtJefeA))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.readFlag").value(true))
                    .andExpect(jsonPath("$.readAt").isNotEmpty());
            mockMvc.perform(patch("/api/v1/workflows/notifications/{id}/read", firstNotif.getId()).with(jwtJefeA))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.readFlag").value(true));

            WorkflowTaskSummaryDTO summaryA = workflowService.getMyTasksSummary("jefe.notif", Set.of("CH_NOTIF_AUT_JEFE"), null);
            WorkflowTaskSummaryDTO summaryB = workflowService.getMyTasksSummary("jefe.segundo", Set.of("CH_NOTIF_AUT_JEFE"), null);
            assertEquals(1, summaryA.getTotalPendingTasks());
            assertEquals(0, summaryA.getUnreadNotifications(), "Usuario A ya leyó la notificación");
            assertEquals(1, summaryB.getTotalPendingTasks());
            assertEquals(1, summaryB.getUnreadNotifications(), "Usuario B debe seguir viéndola como NO leída");

            List<WorkflowNotificationDTO> unreadB = workflowService.getMyNotifications("jefe.segundo", Set.of("CH_NOTIF_AUT_JEFE"), true, "CAPITAL_HUMANO", null, null);
            assertEquals(1, unreadB.size());
            assertFalse(unreadB.get(0).isReadFlag());

            // 5. Paginación en my-tasks
            List<WorkflowTaskDTO> page0 = workflowService.getMyTasks("jefe.notif", Set.of("CH_NOTIF_AUT_JEFE"), null, "CAPITAL_HUMANO", 0, 1, "asc");
            List<WorkflowTaskDTO> page1 = workflowService.getMyTasks("jefe.notif", Set.of("CH_NOTIF_AUT_JEFE"), null, "CAPITAL_HUMANO", 1, 1, "asc");
            assertEquals(1, page0.size());
            assertTrue(page1.isEmpty());

            // 6. REJECT con intento de sobrescribir approved=true desde el cliente -> el motor impone approved=false y genera TASK_REJECTED
            inst = workflowService.completeTask(
                    inst.getActiveTasks().get(0).getTaskId(),
                    CompleteWorkflowTaskRequest.builder()
                            .action("REJECT")
                            .comment("Corregir periodo")
                            .variables(java.util.Map.of("approved", true))
                            .build(),
                    "jefe.notif",
                    Set.of("CH_NOTIF_AUT_JEFE"));
            assertEquals(Boolean.FALSE, inst.getVariables().get("approved"), "Cliente no puede sobrescribir decisión de REJECT");

            List<WorkflowNotificationDTO> solNotifs = workflowService.getMyNotifications(
                    "solicitante.notif", Set.of("CH_NOTIF_CREAR"), true, "CAPITAL_HUMANO", null, null);
            assertTrue(solNotifs.stream().anyMatch(n -> "TASK_REJECTED".equals(n.getEventType()) && "solicitante.notif".equals(n.getRecipientUser())));
            assertTrue(solNotifs.stream().anyMatch(n -> "TASK_ASSIGNED".equals(n.getEventType()) && "solicitante.notif".equals(n.getRecipientUser())));

            // 7. Solicitante completa y jefe aprueba -> genera notificación PROCESS_COMPLETED
            inst = workflowService.completeTask(
                    inst.getActiveTasks().get(0).getTaskId(),
                    CompleteWorkflowTaskRequest.builder().action("COMPLETE").comment("Corregido").build(),
                    "solicitante.notif",
                    Set.of("CH_NOTIF_CREAR"));
            inst = workflowService.completeTask(
                    inst.getActiveTasks().get(0).getTaskId(),
                    CompleteWorkflowTaskRequest.builder().action("APPROVE").comment("Aprobado").build(),
                    "jefe.notif",
                    Set.of("CH_NOTIF_AUT_JEFE"));
            assertEquals("COMPLETED", inst.getStatus());

            List<WorkflowNotificationDTO> solFinalNotifs = workflowService.getMyNotifications(
                    "solicitante.notif", Set.of("CH_NOTIF_CREAR"), false, "CAPITAL_HUMANO", null, null);
            assertTrue(solFinalNotifs.stream().anyMatch(n -> "PROCESS_COMPLETED".equals(n.getEventType()) && "solicitante.notif".equals(n.getRecipientUser())));
        } finally {
            if (depId != null) repositoryService.deleteDeployment(depId, true);
        }
    }
}
