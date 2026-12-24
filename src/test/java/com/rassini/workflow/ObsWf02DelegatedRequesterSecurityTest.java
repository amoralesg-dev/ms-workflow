package com.rassini.workflow;

import com.rassini.workflow.dto.StartWorkflowInstanceRequest;
import com.rassini.workflow.dto.WorkflowInstanceDTO;
import com.rassini.workflow.service.WorkflowEngineService;
import org.flowable.engine.RuntimeService;
import org.flowable.engine.TaskService;
import org.flowable.task.api.Task;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ObsWf02DelegatedRequesterSecurityTest {

    @Autowired
    private WorkflowEngineService workflowEngineService;

    @Autowired
    private TaskService taskService;

    @Autowired
    private RuntimeService runtimeService;

    @Test
    @WithMockUser(username = "SYSTEM_SERVICE", authorities = {"ROLE_SERVICE", "WORKFLOW_INSTANCIAS_CREAR"})
    void s2sConRequestedByHumanoAsignaNominalmenteUtIdentificaNecesidadYRegistraAuditoriaDual() {
        String bk = "REQ-OBS-WF-02-" + UUID.randomUUID().toString().substring(0, 8);
        StartWorkflowInstanceRequest req = StartWorkflowInstanceRequest.builder()
                .applicationCode("POLIZA_ELECTRONICA")
                .processDefinitionKey("EVALUACION_PROVEEDORES")
                .businessKey(bk)
                .businessEntityType("REQUISICION")
                .businessEntityId(bk)
                .costCenterCode("9079")
                .requestedBy("s2_solicitante")
                .variables(Map.of("existeContrato", false))
                .build();

        WorkflowInstanceDTO dto = workflowEngineService.startInstance(req, "SYSTEM_SERVICE");

        assertThat(dto.getRequestedBy()).isEqualTo("s2_solicitante");
        assertThat(runtimeService.getVariable(dto.getProcessInstanceId(), "requestedBy")).isEqualTo("s2_solicitante");
        assertThat(runtimeService.getVariable(dto.getProcessInstanceId(), "initiatedByService")).isEqualTo("SYSTEM_SERVICE");

        List<Task> tasks = taskService.createTaskQuery()
                .processInstanceId(dto.getProcessInstanceId())
                .list();
        assertThat(tasks).isNotEmpty();
        assertThat(tasks.get(0).getTaskDefinitionKey()).isEqualTo("ut_identifica_necesidad");
        assertThat(tasks.get(0).getAssignee()).isEqualTo("s2_solicitante");
    }

    @Test
    @WithMockUser(username = "SYSTEM_SERVICE", authorities = {"ROLE_SERVICE", "WORKFLOW_INSTANCIAS_CREAR"})
    void s2sSinRequestedByEnEvaluacionProveedoresRechazaAcceso() {
        String bk = "REQ-OBS-WF-02-NOUSER-" + UUID.randomUUID().toString().substring(0, 6);
        StartWorkflowInstanceRequest req = StartWorkflowInstanceRequest.builder()
                .applicationCode("POLIZA_ELECTRONICA")
                .processDefinitionKey("EVALUACION_PROVEEDORES")
                .businessKey(bk)
                .businessEntityType("REQUISICION")
                .businessEntityId(bk)
                .costCenterCode("9079")
                .variables(Map.of("existeContrato", false))
                .build();

        assertThatThrownBy(() -> workflowEngineService.startInstance(req, "SYSTEM_SERVICE"))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("identidad humana");
    }

    @Test
    @WithMockUser(username = "SYSTEM_SERVICE", authorities = {"ROLE_SERVICE", "WORKFLOW_INSTANCIAS_CREAR"})
    void s2sNoPuedeDelegarSystemServiceComoHumano() {
        String bk = "REQ-OBS-WF-02-SYS-" + UUID.randomUUID().toString().substring(0, 6);
        StartWorkflowInstanceRequest req = StartWorkflowInstanceRequest.builder()
                .applicationCode("POLIZA_ELECTRONICA")
                .processDefinitionKey("EVALUACION_PROVEEDORES")
                .businessKey(bk)
                .businessEntityType("REQUISICION")
                .businessEntityId(bk)
                .costCenterCode("9079")
                .requestedBy("SYSTEM_SERVICE")
                .build();

        assertThatThrownBy(() -> workflowEngineService.startInstance(req, "SYSTEM_SERVICE"))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("SYSTEM_SERVICE");
    }

    @Test
    @WithMockUser(username = "s2_solicitante", authorities = {"WORKFLOW_INSTANCIAS_CREAR", "POLIZA_EV_REQUISICION_CREAR"})
    void usuarioHumanoNoPuedeSuplantarAOtroUsuario() {
        String bk = "REQ-OBS-WF-02-SPOOF-" + UUID.randomUUID().toString().substring(0, 6);
        StartWorkflowInstanceRequest req = StartWorkflowInstanceRequest.builder()
                .applicationCode("POLIZA_ELECTRONICA")
                .processDefinitionKey("EVALUACION_PROVEEDORES")
                .businessKey(bk)
                .businessEntityType("REQUISICION")
                .businessEntityId(bk)
                .costCenterCode("9079")
                .requestedBy("s2_autorizador_cc")
                .build();

        assertThatThrownBy(() -> workflowEngineService.startInstance(req, "s2_solicitante"))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("otro usuario");
    }
}
