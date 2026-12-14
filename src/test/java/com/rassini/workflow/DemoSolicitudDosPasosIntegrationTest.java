package com.rassini.workflow;

import com.rassini.workflow.dto.CompleteWorkflowTaskRequest;
import com.rassini.workflow.dto.StartWorkflowInstanceRequest;
import com.rassini.workflow.dto.WorkflowDefinitionDTO;
import com.rassini.workflow.dto.WorkflowHistoryItemDTO;
import com.rassini.workflow.dto.WorkflowInstanceDTO;
import com.rassini.workflow.dto.WorkflowNotificationDTO;
import com.rassini.workflow.dto.WorkflowTaskDTO;
import com.rassini.workflow.exception.BusinessException;
import com.rassini.workflow.service.WorkflowEngineService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class DemoSolicitudDosPasosIntegrationTest {

    @Autowired
    private WorkflowEngineService workflowService;

    private static final String APP = "POLIZA_ELECTRONICA";
    private static final String KEY = "DEMO_SOLICITUD_DOS_PASOS";
    private static final String SOLICITANTE = "s2_solicitante";
    private static final String AUTORIZADOR = "s2_autorizador_cc";
    private static final Set<String> ROLES_SOL = Set.of("POLIZA_EV_REQUISICION_CREAR", "WORKFLOW_TAREA_COMPLETAR");
    private static final Set<String> ROLES_AUT = Set.of("POLIZA_EV_AUT_JEFE_CC", "WORKFLOW_TAREA_COMPLETAR");

    @Test
    void despliegueYNoRegresion_demoYEvaluacionProveedoresActivos() {
        List<WorkflowDefinitionDTO> defs = workflowService.listDefinitions(APP);
        assertTrue(defs.stream().anyMatch(d -> KEY.equals(d.getProcessDefinitionKey())),
                "Debe estar desplegada la definición DEMO_SOLICITUD_DOS_PASOS");
        assertTrue(defs.stream().anyMatch(d -> "EVALUACION_PROVEEDORES".equals(d.getProcessDefinitionKey())),
                "No regresión: EVALUACION_PROVEEDORES debe seguir desplegada");

        StartWorkflowInstanceRequest req = StartWorkflowInstanceRequest.builder()
                .applicationCode(APP)
                .processDefinitionKey(KEY)
                .businessKey("DEMO-DIAGRAM-001")
                .businessEntityType("DEMO_SOLICITUD")
                .businessEntityId("D-DIAG")
                .costCenterCode("9079")
                .build();
        WorkflowInstanceDTO inst = workflowService.startInstance(req, SOLICITANTE);

        String xml = workflowService.getInstanceBpmnXml(inst.getProcessInstanceId());
        assertNotNull(xml);
        assertTrue(xml.contains("DEMO_SOLICITUD_DOS_PASOS"));
        assertTrue(xml.contains("bpmndi:BPMNDiagram"));

        byte[] diagram = workflowService.getInstanceDiagram(inst.getProcessInstanceId());
        assertNotNull(diagram);
        assertTrue(diagram.length > 100, "El diagrama BPMN PNG debe generarse con BPMN-DI");
    }

    @Test
    void flujoAprobacion_idempotenciaNotificacionesHistorial() {
        StartWorkflowInstanceRequest req = StartWorkflowInstanceRequest.builder()
                .applicationCode(APP)
                .processDefinitionKey(KEY)
                .businessKey("DEMO-APPROVE-001")
                .businessEntityType("DEMO_SOLICITUD")
                .businessEntityId("D-001")
                .idempotencyKey("IDEM-DEMO-APPROVE-001")
                .costCenterCode("9079")
                .variables(Map.of("asunto", "Solicitud Demo Aprobación", "montoEstimado", 15000))
                .build();

        WorkflowInstanceDTO inst1 = workflowService.startInstance(req, SOLICITANTE);
        WorkflowInstanceDTO inst2 = workflowService.startInstance(req, SOLICITANTE);
        assertEquals(inst1.getProcessInstanceId(), inst2.getProcessInstanceId(), "Idempotencia en inicio");
        assertEquals("ut_demo_captura", inst1.getCurrentActivityId());

        // Tarea 1: Solicitante completa Capturar Solicitud
        String t1 = inst1.getActiveTasks().get(0).getTaskId();
        CompleteWorkflowTaskRequest completeReq = new CompleteWorkflowTaskRequest();
        completeReq.setAction("COMPLETE");
        completeReq.setComment("Captura lista para autorización");

        WorkflowInstanceDTO afterT1 = workflowService.completeTask(t1, completeReq, SOLICITANTE, ROLES_SOL);
        assertEquals("ACTIVE", afterT1.getStatus());
        assertEquals("ut_demo_autorizacion", afterT1.getCurrentActivityId());

        // Notificación generada para grupo autorizador
        List<WorkflowNotificationDTO> autNotifs = workflowService.getMyNotifications(AUTORIZADOR, ROLES_AUT);
        assertTrue(autNotifs.stream().anyMatch(n -> inst1.getProcessInstanceId().equals(n.getProcessInstanceId())));

        // Tarea 2: Autorizador aprueba
        String t2 = afterT1.getActiveTasks().get(0).getTaskId();
        CompleteWorkflowTaskRequest approveReq = new CompleteWorkflowTaskRequest();
        approveReq.setAction("APPROVE");
        approveReq.setComment("Aprobado en demostración");

        WorkflowInstanceDTO finished = workflowService.completeTask(t2, approveReq, AUTORIZADOR, ROLES_AUT);
        assertEquals("COMPLETED", finished.getStatus());

        List<WorkflowHistoryItemDTO> history = workflowService.getInstanceHistory(inst1.getProcessInstanceId());
        assertTrue(history.stream().anyMatch(h -> "end_demo_aprobado".equals(h.getActivityId())));
        assertTrue(history.stream().anyMatch(h -> "APPROVE".equals(h.getActionType()) && AUTORIZADOR.equals(h.getPerformedBy())));
    }

    @Test
    void flujoRechazo_requiereComentarioYTerminaEnRechazado() {
        StartWorkflowInstanceRequest req = StartWorkflowInstanceRequest.builder()
                .applicationCode(APP)
                .processDefinitionKey(KEY)
                .businessKey("DEMO-REJECT-001")
                .businessEntityType("DEMO_SOLICITUD")
                .businessEntityId("D-002")
                .costCenterCode("9079")
                .build();

        WorkflowInstanceDTO inst = workflowService.startInstance(req, SOLICITANTE);
        CompleteWorkflowTaskRequest completeReq = new CompleteWorkflowTaskRequest();
        completeReq.setAction("COMPLETE");
        WorkflowInstanceDTO afterT1 = workflowService.completeTask(
                inst.getActiveTasks().get(0).getTaskId(), completeReq, SOLICITANTE, ROLES_SOL);

        String t2 = afterT1.getActiveTasks().get(0).getTaskId();
        CompleteWorkflowTaskRequest rejectNoComment = new CompleteWorkflowTaskRequest();
        rejectNoComment.setAction("REJECT");
        assertThrows(BusinessException.class, () ->
                workflowService.completeTask(t2, rejectNoComment, AUTORIZADOR, ROLES_AUT));

        CompleteWorkflowTaskRequest rejectReq = new CompleteWorkflowTaskRequest();
        rejectReq.setAction("REJECT");
        rejectReq.setComment("Rechazado por falta de presupuesto");
        WorkflowInstanceDTO finished = workflowService.completeTask(t2, rejectReq, AUTORIZADOR, ROLES_AUT);
        assertEquals("COMPLETED", finished.getStatus());

        List<WorkflowHistoryItemDTO> history = workflowService.getInstanceHistory(inst.getProcessInstanceId());
        assertTrue(history.stream().anyMatch(h -> "end_demo_rechazado".equals(h.getActivityId())));
        assertTrue(history.stream().anyMatch(h -> "REJECT".equals(h.getActionType())));
    }

    @Test
    void flujoDevolucion_retornaASolicitanteYConservaHistorial() {
        StartWorkflowInstanceRequest req = StartWorkflowInstanceRequest.builder()
                .applicationCode(APP)
                .processDefinitionKey(KEY)
                .businessKey("DEMO-RETURN-001")
                .businessEntityType("DEMO_SOLICITUD")
                .businessEntityId("D-003")
                .costCenterCode("9079")
                .build();

        WorkflowInstanceDTO inst = workflowService.startInstance(req, SOLICITANTE);

        // 1ra captura
        CompleteWorkflowTaskRequest c1 = new CompleteWorkflowTaskRequest();
        c1.setAction("COMPLETE");
        c1.setComment("Primera captura");
        WorkflowInstanceDTO atAut1 = workflowService.completeTask(
                inst.getActiveTasks().get(0).getTaskId(), c1, SOLICITANTE, ROLES_SOL);

        // Autorizador devuelve con RETURN
        CompleteWorkflowTaskRequest ret = new CompleteWorkflowTaskRequest();
        ret.setAction("RETURN");
        ret.setComment("Favor de corregir monto y adjuntar soporte");
        WorkflowInstanceDTO returned = workflowService.completeTask(
                atAut1.getActiveTasks().get(0).getTaskId(), ret, AUTORIZADOR, ROLES_AUT);
        assertEquals("ACTIVE", returned.getStatus());
        assertEquals("ut_demo_captura", returned.getCurrentActivityId());

        // Solicitante ve nuevamente la tarea en su bandeja
        List<WorkflowTaskDTO> solTasks = workflowService.getMyTasks(SOLICITANTE, ROLES_SOL, "9079", APP);
        assertTrue(solTasks.stream().anyMatch(t -> inst.getProcessInstanceId().equals(t.getProcessInstanceId())));

        // 2da captura corregida -> reenvío al autorizador
        CompleteWorkflowTaskRequest c2 = new CompleteWorkflowTaskRequest();
        c2.setAction("COMPLETE");
        c2.setComment("Corrección aplicada");
        WorkflowInstanceDTO atAut2 = workflowService.completeTask(
                returned.getActiveTasks().get(0).getTaskId(), c2, SOLICITANTE, ROLES_SOL);
        assertEquals("ut_demo_autorizacion", atAut2.getCurrentActivityId());

        // Autorizador aprueba finalmente
        CompleteWorkflowTaskRequest app = new CompleteWorkflowTaskRequest();
        app.setAction("APPROVE");
        app.setComment("Aprobado tras corrección");
        WorkflowInstanceDTO finished = workflowService.completeTask(
                atAut2.getActiveTasks().get(0).getTaskId(), app, AUTORIZADOR, ROLES_AUT);
        assertEquals("COMPLETED", finished.getStatus());

        List<WorkflowHistoryItemDTO> history = workflowService.getInstanceHistory(inst.getProcessInstanceId());
        assertTrue(history.stream().anyMatch(h -> "RETURN".equals(h.getActionType())));
        assertTrue(history.stream().anyMatch(h -> "APPROVE".equals(h.getActionType())));
    }

    @Test
    void seguridad_segregacionDeFuncionesYUsuarioSinPermiso() {
        StartWorkflowInstanceRequest req = StartWorkflowInstanceRequest.builder()
                .applicationCode(APP)
                .processDefinitionKey(KEY)
                .businessKey("DEMO-SEC-001")
                .businessEntityType("DEMO_SOLICITUD")
                .businessEntityId("D-004")
                .costCenterCode("9079")
                .build();

        WorkflowInstanceDTO inst = workflowService.startInstance(req, SOLICITANTE);
        CompleteWorkflowTaskRequest c1 = new CompleteWorkflowTaskRequest();
        c1.setAction("COMPLETE");
        WorkflowInstanceDTO atAut = workflowService.completeTask(
                inst.getActiveTasks().get(0).getTaskId(), c1, SOLICITANTE, ROLES_SOL);
        String autTaskId = atAut.getActiveTasks().get(0).getTaskId();

        CompleteWorkflowTaskRequest approveReq = new CompleteWorkflowTaskRequest();
        approveReq.setAction("APPROVE");
        approveReq.setComment("Intento no autorizado");

        // 1. Segregación de funciones: solicitante no puede aprobar su propia solicitud aunque tuviera el permiso
        assertThrows(AccessDeniedException.class, () ->
                workflowService.completeTask(autTaskId, approveReq, SOLICITANTE, Set.of("POLIZA_EV_AUT_JEFE_CC", "WORKFLOW_TAREA_COMPLETAR")));

        // 2. Usuario sin permiso POLIZA_EV_AUT_JEFE_CC recibe AccessDeniedException
        assertThrows(AccessDeniedException.class, () ->
                workflowService.completeTask(autTaskId, approveReq, "s2_comprador", Set.of("POLIZA_EV_COMPRADOR", "WORKFLOW_TAREA_COMPLETAR")));
    }
}
