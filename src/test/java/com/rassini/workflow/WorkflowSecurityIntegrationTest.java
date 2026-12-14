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

    @org.springframework.beans.factory.annotation.Value("${app.security.service-api-key:}")
    private String configuredServiceApiKey;

    @Test
    void serviceApiKeyFilterIgnoraHeadersActingYNoEscalaPrivilegios() throws Exception {
        org.springframework.mock.web.MockHttpServletRequest req = new org.springframework.mock.web.MockHttpServletRequest();
        req.addHeader("X-Service-Api-Key", configuredServiceApiKey);
        req.addHeader("X-Acting-User", "super_admin_spoof");
        req.addHeader("X-Acting-Roles", "ROLE_ADMIN,POLIZA_DIRECTOR_FINANZAS");
        req.addHeader("X-Cost-Center", "9999");

        org.springframework.security.core.context.SecurityContextHolder.clearContext();
        serviceApiKeyFilter.doFilter(req, new org.springframework.mock.web.MockHttpServletResponse(),
                new org.springframework.mock.web.MockFilterChain());

        var auth = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        org.junit.jupiter.api.Assertions.assertNotNull(auth);
        org.junit.jupiter.api.Assertions.assertEquals("SYSTEM_SERVICE", auth.getName());
        org.junit.jupiter.api.Assertions.assertTrue(auth.getAuthorities().stream()
                .noneMatch(a -> a.getAuthority().contains("ADMIN") || a.getAuthority().contains("DIRECTOR") || a.getAuthority().startsWith("CC_")));
        org.springframework.security.core.context.SecurityContextHolder.clearContext();
    }

    @Test
    void aislamientoEntreAplicacionesPolizaYCapitalHumano() {
        var polizaDefs = workflowService.listDefinitions("POLIZA_ELECTRONICA");
        var chDefs = workflowService.listDefinitions("CAPITAL_HUMANO");
        org.junit.jupiter.api.Assertions.assertFalse(polizaDefs.isEmpty());
        org.junit.jupiter.api.Assertions.assertTrue(chDefs.isEmpty());
    }

    // =========================================================================
    // PRUEBAS S02-04: PROTECCIÓN IDOR, AISLAMIENTO POR APPLICATION_CODE Y TAREAS
    // =========================================================================

    @Test
    void accesoAutorizadoAInstanciaHistorialDiagramaXmlYTarea() throws Exception {
        WorkflowInstanceDTO instance = startTestInstance("REQ-S0204-OK", "9101", "solicitante.ok");
        String pid = instance.getProcessInstanceId();
        String taskId = instance.getActiveTasks().get(0).getTaskId();

        var jwtAutorizado = org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt()
                .jwt(j -> j.subject("solicitante.ok"))
                .authorities(
                        new org.springframework.security.core.authority.SimpleGrantedAuthority("WORKFLOW_INSTANCIA_VER"),
                        new org.springframework.security.core.authority.SimpleGrantedAuthority("WORKFLOW_TAREA_VER"),
                        new org.springframework.security.core.authority.SimpleGrantedAuthority("POLIZA_EV_REQUISICION_CREAR"));

        mockMvc.perform(get("/api/v1/workflows/instances/{id}", pid).with(jwtAutorizado))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/workflows/instances/{id}/history", pid).with(jwtAutorizado))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/workflows/instances/{id}/diagram", pid).with(jwtAutorizado))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/workflows/instances/{id}/xml", pid).with(jwtAutorizado))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/workflows/tasks/{id}", taskId).with(jwtAutorizado))
                .andExpect(status().isOk());
    }

    @Test
    void usuarioDeOtraAplicacionNoPuedeAccederAInstanciaHistorialDiagramaNiXml() throws Exception {
        WorkflowInstanceDTO instance = startTestInstance("REQ-S0204-IDOR", "9102", "solicitante.poliza");
        String pid = instance.getProcessInstanceId();

        // Usuario perteneciente a CAPITAL_HUMANO (prefijo CH_) con permiso genérico WORKFLOW_INSTANCIA_VER
        var jwtOtraApp = org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt()
                .jwt(j -> j.subject("usuario.ch"))
                .authorities(
                        new org.springframework.security.core.authority.SimpleGrantedAuthority("WORKFLOW_INSTANCIA_VER"),
                        new org.springframework.security.core.authority.SimpleGrantedAuthority("CH_VACACIONES_VER"));

        mockMvc.perform(get("/api/v1/workflows/instances/{id}", pid).with(jwtOtraApp))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/workflows/instances/{id}/history", pid).with(jwtOtraApp))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/workflows/instances/{id}/diagram", pid).with(jwtOtraApp))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/workflows/instances/{id}/xml", pid).with(jwtOtraApp))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/workflows/instances")
                        .param("applicationCode", "POLIZA_ELECTRONICA")
                        .with(jwtOtraApp))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/workflows/definitions")
                        .param("applicationCode", "POLIZA_ELECTRONICA")
                        .with(jwtOtraApp))
                .andExpect(status().isForbidden());
    }

    @Test
    void usuarioNoAsignadoNoPuedeVerNiCompletarTareaDeOtroUsuario() throws Exception {
        WorkflowInstanceDTO instance = startTestInstance("REQ-S0204-TASK", "9103", "solicitante.dueno");
        String taskId = instance.getActiveTasks().get(0).getTaskId();

        // Otro usuario de la misma aplicación pero NO es el assignee de la tarea
        var jwtOtroUsuario = org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt()
                .jwt(j -> j.subject("otro.usuario"))
                .authorities(
                        new org.springframework.security.core.authority.SimpleGrantedAuthority("WORKFLOW_TAREA_VER"),
                        new org.springframework.security.core.authority.SimpleGrantedAuthority("WORKFLOW_TAREA_COMPLETAR"),
                        new org.springframework.security.core.authority.SimpleGrantedAuthority("POLIZA_EV_REQUISICION_CREAR"));

        mockMvc.perform(get("/api/v1/workflows/tasks/{id}", taskId).with(jwtOtroUsuario))
                .andExpect(status().isForbidden());

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .post("/api/v1/workflows/tasks/{id}/complete", taskId)
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"COMPLETE\",\"comment\":\"Intento indebido\"}")
                        .with(jwtOtroUsuario))
                .andExpect(status().isForbidden());
    }

    @Test
    void jwtSinPermisosRequeridosRecibe403() throws Exception {
        var jwtSinPermisos = org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt()
                .jwt(j -> j.subject("usuario.basico"))
                .authorities(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_USER"));

        mockMvc.perform(get("/api/v1/workflows/definitions").with(jwtSinPermisos))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/workflows/notifications").with(jwtSinPermisos))
                .andExpect(status().isForbidden());
        // my-tasks permite isAuthenticated() para soportar delegados temporales en Portal de Empleados,
        // pero un usuario sin tareas asignadas ni delegadas únicamente recibe lista vacía (sin fuga de datos).
        mockMvc.perform(get("/api/v1/workflows/tasks/my-tasks").with(jwtSinPermisos))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$").isEmpty());
    }

    @Test
    void workflowAdminCorporativoPuedeConsultarInstanciaYHistorial() throws Exception {
        WorkflowInstanceDTO instance = startTestInstance("REQ-S0204-ADMIN", "9104", "solicitante.admin");
        String pid = instance.getProcessInstanceId();

        var jwtAdmin = org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt()
                .jwt(j -> j.subject("corp.wf.admin"))
                .authorities(
                        new org.springframework.security.core.authority.SimpleGrantedAuthority("WORKFLOW_INSTANCIA_VER"),
                        new org.springframework.security.core.authority.SimpleGrantedAuthority("WORKFLOW_ADMIN"));

        mockMvc.perform(get("/api/v1/workflows/instances/{id}", pid).with(jwtAdmin))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/workflows/instances/{id}/history", pid).with(jwtAdmin))
                .andExpect(status().isOk());
    }

    private WorkflowInstanceDTO startTestInstance(String businessKey, String entityId, String requestedBy) {
        return workflowService.startInstance(
                StartWorkflowInstanceRequest.builder()
                        .applicationCode("POLIZA_ELECTRONICA")
                        .processDefinitionKey("EVALUACION_PROVEEDORES")
                        .businessKey(businessKey)
                        .businessEntityType("REQUISICION")
                        .businessEntityId(entityId)
                        .costCenterCode("9079")
                        .build(),
                requestedBy);
    }
}
