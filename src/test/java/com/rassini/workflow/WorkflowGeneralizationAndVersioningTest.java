package com.rassini.workflow;

import com.rassini.workflow.dto.CompleteWorkflowTaskRequest;
import com.rassini.workflow.dto.StartWorkflowInstanceRequest;
import com.rassini.workflow.dto.WorkflowDefinitionDTO;
import com.rassini.workflow.dto.WorkflowInstanceDTO;
import com.rassini.workflow.exception.BusinessException;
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
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class WorkflowGeneralizationAndVersioningTest {

    @Autowired
    private RepositoryService repositoryService;

    @Autowired
    private WorkflowEngineService workflowService;

    @Autowired
    private MockMvc mockMvc;

    private static final String BPMN_V1 = """
            <?xml version="1.0" encoding="UTF-8"?>
            <definitions xmlns="http://www.omg.org/spec/BPMN/20100524/MODEL"
                         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
                         xmlns:flowable="http://flowable.org/bpmn"
                         targetNamespace="http://www.rassini.com/bpmn/ch">
                <process id="SOLICITUD_VACACIONES" name="Solicitud Vacaciones v1" isExecutable="true">
                    <startEvent id="start_vac"/>
                    <userTask id="revisar_jefe" name="Revisión Jefe" flowable:candidateGroups="CH_VAC_AUT_JEFE"/>
                    <exclusiveGateway id="gw_dec"/>
                    <userTask id="corregir_sol" name="Corregir Solicitud" flowable:assignee="${requestedBy}" flowable:candidateGroups="CH_VAC_CREAR"/>
                    <endEvent id="end_ok"/>
                    <sequenceFlow id="f1" sourceRef="start_vac" targetRef="revisar_jefe"/>
                    <sequenceFlow id="f2" sourceRef="revisar_jefe" targetRef="gw_dec"/>
                    <sequenceFlow id="f_yes" sourceRef="gw_dec" targetRef="end_ok">
                        <conditionExpression xsi:type="tFormalExpression"><![CDATA[${approved == true}]]></conditionExpression>
                    </sequenceFlow>
                    <sequenceFlow id="f_no" sourceRef="gw_dec" targetRef="corregir_sol">
                        <conditionExpression xsi:type="tFormalExpression"><![CDATA[${approved == false}]]></conditionExpression>
                    </sequenceFlow>
                    <sequenceFlow id="f_ret" sourceRef="corregir_sol" targetRef="revisar_jefe"/>
                </process>
            </definitions>
            """;

    private static final String BPMN_V2 = """
            <?xml version="1.0" encoding="UTF-8"?>
            <definitions xmlns="http://www.omg.org/spec/BPMN/20100524/MODEL"
                         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
                         xmlns:flowable="http://flowable.org/bpmn"
                         targetNamespace="http://www.rassini.com/bpmn/ch">
                <process id="SOLICITUD_VACACIONES" name="Solicitud Vacaciones v2" isExecutable="true">
                    <startEvent id="start_vac"/>
                    <userTask id="revisar_jefe" name="Revisión Jefe v2" flowable:candidateGroups="CH_VAC_AUT_JEFE"/>
                    <exclusiveGateway id="gw_dec"/>
                    <userTask id="revisar_rh" name="VoBo RH v2" flowable:candidateGroups="CH_VAC_VOBO_RH"/>
                    <userTask id="corregir_sol" name="Corregir Solicitud" flowable:assignee="${requestedBy}" flowable:candidateGroups="CH_VAC_CREAR"/>
                    <endEvent id="end_ok"/>
                    <sequenceFlow id="f1" sourceRef="start_vac" targetRef="revisar_jefe"/>
                    <sequenceFlow id="f2" sourceRef="revisar_jefe" targetRef="gw_dec"/>
                    <sequenceFlow id="f_yes" sourceRef="gw_dec" targetRef="revisar_rh">
                        <conditionExpression xsi:type="tFormalExpression"><![CDATA[${approved == true}]]></conditionExpression>
                    </sequenceFlow>
                    <sequenceFlow id="f_no" sourceRef="gw_dec" targetRef="corregir_sol">
                        <conditionExpression xsi:type="tFormalExpression"><![CDATA[${approved == false}]]></conditionExpression>
                    </sequenceFlow>
                    <sequenceFlow id="f_ret" sourceRef="corregir_sol" targetRef="revisar_jefe"/>
                    <sequenceFlow id="f_end" sourceRef="revisar_rh" targetRef="end_ok"/>
                </process>
            </definitions>
            """;

    @Test
    void motorGenerico_variablesEstandar_versionadoV1V2_ySinFallback9079() {
        String dep1Id = null;
        String dep2Id = null;
        try {
            // 1. Desplegar v1 de un proceso de CAPITAL_HUMANO sin prefijo ut_autorizacion_
            dep1Id = repositoryService.createDeployment()
                    .name("test-vac-v1")
                    .addString("SOLICITUD_VACACIONES.bpmn20.xml", BPMN_V1)
                    .deploy()
                    .getId();

            WorkflowInstanceDTO instV1 = workflowService.startInstance(
                    StartWorkflowInstanceRequest.builder()
                            .applicationCode("CAPITAL_HUMANO")
                            .processDefinitionKey("SOLICITUD_VACACIONES")
                            .businessKey("VAC-001")
                            .businessEntityType("VACACIONES")
                            .businessEntityId("501")
                            .build(),
                    "empleado.uno");

            assertEquals(1, instV1.getProcessDefinitionVersion());
            assertNull(instV1.getCostCenterCode(), "No debe inyectar fallback hardcodeado 9079");
            assertEquals("revisar_jefe", instV1.getCurrentActivityId());
            assertEquals(List.of("APPROVE", "REJECT", "RETURN"), instV1.getActiveTasks().get(0).getAllowedActions());

            // 2. Desplegar v2 mientras instV1 sigue activa
            dep2Id = repositoryService.createDeployment()
                    .name("test-vac-v2")
                    .addString("SOLICITUD_VACACIONES.bpmn20.xml", BPMN_V2)
                    .deploy()
                    .getId();

            List<WorkflowDefinitionDTO> latestOnly = workflowService.listDefinitions("CAPITAL_HUMANO", false);
            List<WorkflowDefinitionDTO> allVersions = workflowService.listDefinitions("CAPITAL_HUMANO", true);
            assertEquals(1, latestOnly.size());
            assertEquals(2, latestOnly.get(0).getVersion());
            assertTrue(allVersions.size() >= 2);

            // 3. Nueva instancia utiliza v2
            WorkflowInstanceDTO instV2 = workflowService.startInstance(
                    StartWorkflowInstanceRequest.builder()
                            .applicationCode("CAPITAL_HUMANO")
                            .processDefinitionKey("SOLICITUD_VACACIONES")
                            .businessKey("VAC-002")
                            .businessEntityType("VACACIONES")
                            .businessEntityId("502")
                            .build(),
                    "empleado.dos");
            assertEquals(2, instV2.getProcessDefinitionVersion());

            // 4. REJECT sin comentario debe fallar con BusinessException
            String taskV1 = instV1.getActiveTasks().get(0).getTaskId();
            assertThrows(BusinessException.class, () -> workflowService.completeTask(
                    taskV1,
                    CompleteWorkflowTaskRequest.builder().action("REJECT").build(),
                    "jefe.ch",
                    Set.of("CH_VAC_AUT_JEFE")));

            // 5. RETURN con comentario en v1 -> usa variable estándar approved=false -> regresa a corregir_sol
            instV1 = workflowService.completeTask(
                    taskV1,
                    CompleteWorkflowTaskRequest.builder().action("RETURN").comment("Ajustar fecha").build(),
                    "jefe.ch",
                    Set.of("CH_VAC_AUT_JEFE"));
            assertEquals("corregir_sol", instV1.getCurrentActivityId());
            assertEquals(Boolean.FALSE, instV1.getVariables().get("approved"));
            assertEquals("RETURN", instV1.getVariables().get("lastAction"));
            assertEquals("revisar_jefe", instV1.getVariables().get("lastTaskKey"));
            assertEquals("jefe.ch", instV1.getVariables().get("lastPerformedBy"));

            // 6. COMPLETE por solicitante -> regresa a revisar_jefe y luego APPROVE -> finaliza v1 (no pasa por revisar_rh de v2)
            instV1 = workflowService.completeTask(
                    instV1.getActiveTasks().get(0).getTaskId(),
                    CompleteWorkflowTaskRequest.builder().action("COMPLETE").comment("Fechas corregidas").build(),
                    "empleado.uno",
                    Set.of("CH_VAC_CREAR"));
            assertEquals("revisar_jefe", instV1.getCurrentActivityId());

            instV1 = workflowService.completeTask(
                    instV1.getActiveTasks().get(0).getTaskId(),
                    CompleteWorkflowTaskRequest.builder().action("APPROVE").comment("Aprobado v1").build(),
                    "jefe.ch",
                    Set.of("CH_VAC_AUT_JEFE"));
            assertEquals("COMPLETED", instV1.getStatus());
            assertEquals(1, instV1.getProcessDefinitionVersion());

            // 7. APPROVE en v2 -> avanza a revisar_rh (propio de v2)
            instV2 = workflowService.completeTask(
                    instV2.getActiveTasks().get(0).getTaskId(),
                    CompleteWorkflowTaskRequest.builder().action("APPROVE").comment("Aprobado jefe v2").build(),
                    "jefe.ch",
                    Set.of("CH_VAC_AUT_JEFE"));
            assertEquals("revisar_rh", instV2.getCurrentActivityId());
            assertEquals(2, instV2.getProcessDefinitionVersion());
        } finally {
            if (dep2Id != null) repositoryService.deleteDeployment(dep2Id, true);
            if (dep1Id != null) repositoryService.deleteDeployment(dep1Id, true);
        }
    }

    @Test
    void requestedBySinPermisoDeAplicacionNoPuedeLeerInstancia() throws Exception {
        WorkflowInstanceDTO inst = workflowService.startInstance(
                StartWorkflowInstanceRequest.builder()
                        .applicationCode("POLIZA_ELECTRONICA")
                        .processDefinitionKey("EVALUACION_PROVEEDORES")
                        .businessKey("REQ-S0202-REVOKED")
                        .businessEntityType("REQUISICION")
                        .businessEntityId("9901")
                        .build(),
                "usuario.revocado");

        // Mismo subject que requestedBy, pero sin permiso de prefijo POLIZA_
        var jwtRevocado = SecurityMockMvcRequestPostProcessors.jwt()
                .jwt(j -> j.subject("usuario.revocado"))
                .authorities(new SimpleGrantedAuthority("WORKFLOW_INSTANCIA_VER"));

        mockMvc.perform(get("/api/v1/workflows/instances/{id}", inst.getProcessInstanceId()).with(jwtRevocado))
                .andExpect(status().isForbidden());
    }
}
