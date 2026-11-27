package com.rassini.workflow;

import com.rassini.workflow.dto.CompleteWorkflowTaskRequest;
import com.rassini.workflow.dto.StartWorkflowInstanceRequest;
import com.rassini.workflow.dto.WorkflowInstanceDTO;
import com.rassini.workflow.service.WorkflowEngineService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class WorkflowSecurityIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private WorkflowEngineService workflowService;

    @Test
    void sinCredenciales_debeRetornar401() throws Exception {
        mockMvc.perform(get("/api/v1/workflows/definitions"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void identidadTecnicaNoPuedeCompletarTareaHumana() {
        WorkflowInstanceDTO instance = workflowService.startInstance(
                StartWorkflowInstanceRequest.builder()
                        .applicationCode("POLIZA_ELECTRONICA")
                        .processDefinitionKey("EVALUACION_PROVEEDORES")
                        .businessKey("REQ-SEC-001")
                        .businessEntityType("REQUISICION")
                        .businessEntityId("9001")
                        .costCenterCode("9079")
                        .build(),
                "test_demo");

        String taskId = instance.getActiveTasks().get(0).getTaskId();
        assertThrows(AccessDeniedException.class, () -> workflowService.completeTask(
                taskId,
                CompleteWorkflowTaskRequest.builder().action("COMPLETE").comment("Intento tecnico").variables(Map.of()).build(),
                "poliza-electronica-service",
                Set.of("ROLE_SERVICE")));
    }

    @Test
    void adminSinPermisoFuncionalNoPuedeCompletarTarea() {
        WorkflowInstanceDTO instance = workflowService.startInstance(
                StartWorkflowInstanceRequest.builder()
                        .applicationCode("POLIZA_ELECTRONICA")
                        .processDefinitionKey("EVALUACION_PROVEEDORES")
                        .businessKey("REQ-SEC-002")
                        .businessEntityType("REQUISICION")
                        .businessEntityId("9002")
                        .costCenterCode("9079")
                        .build(),
                "test_demo");

        String taskId = instance.getActiveTasks().get(0).getTaskId();
        assertThrows(AccessDeniedException.class, () -> workflowService.completeTask(
                taskId,
                CompleteWorkflowTaskRequest.builder().action("COMPLETE").comment("Intento admin").variables(Map.of()).build(),
                "admin",
                Set.of("ROLE_ADMIN", "IAM_ADMIN", "POLIZA_ADMIN_APP")));
    }

    @org.springframework.beans.factory.annotation.Autowired
    private com.rassini.workflow.security.ServiceApiKeyAuthenticationFilter serviceApiKeyFilter;

    @org.springframework.beans.factory.annotation.Value("${rassini.workflow.security.service-api-key:}")
    private String configuredServiceApiKey;

    @Test
    void serviceApiKeyFilterIgnoraHeadersActingYNoEscalaPrivilegios() throws Exception {
        org.springframework.mock.web.MockHttpServletRequest req = new org.springframework.mock.web.MockHttpServletRequest();
        req.addHeader("X-Service-Api-Key", "test-key-123");
        req.addHeader("X-Acting-User", "super_admin_spoof");
        req.addHeader("X-Acting-Roles", "ROLE_ADMIN,POLIZA_DIRECTOR_FINANZAS");
        req.addHeader("X-Cost-Center", "9999");

        org.springframework.security.core.context.SecurityContextHolder.clearContext();
        serviceApiKeyFilter.doFilter(req, new org.springframework.mock.web.MockHttpServletResponse(),
                new org.springframework.mock.web.MockFilterChain());

        var auth = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        if (configuredServiceApiKey != null && !configuredServiceApiKey.isBlank()) {
            org.junit.jupiter.api.Assertions.assertNotNull(auth);
            org.junit.jupiter.api.Assertions.assertEquals("SYSTEM_SERVICE", auth.getName());
            org.junit.jupiter.api.Assertions.assertTrue(auth.getAuthorities().stream()
                    .noneMatch(a -> a.getAuthority().contains("ADMIN") || a.getAuthority().contains("DIRECTOR") || a.getAuthority().startsWith("CC_")));
        } else {
            org.junit.jupiter.api.Assertions.assertNull(auth);
        }
        org.springframework.security.core.context.SecurityContextHolder.clearContext();
    }

    @Test
    void aislamientoEntreAplicacionesPolizaYCapitalHumano() {
        var polizaDefs = workflowService.listDefinitions("POLIZA_ELECTRONICA");
        var chDefs = workflowService.listDefinitions("CAPITAL_HUMANO");
        org.junit.jupiter.api.Assertions.assertFalse(polizaDefs.isEmpty());
        org.junit.jupiter.api.Assertions.assertTrue(chDefs.isEmpty());
    }
}
