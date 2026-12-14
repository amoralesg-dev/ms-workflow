package com.rassini.workflow;

import com.rassini.workflow.dto.StartWorkflowInstanceRequest;
import com.rassini.workflow.dto.WorkflowInstanceDTO;
import com.rassini.workflow.security.CustomJwtAuthenticationConverter;
import com.rassini.workflow.service.WorkflowEngineService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class WorkflowOAuth2ClientCredentialsTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CustomJwtAuthenticationConverter jwtConverter;

    @Autowired
    private WorkflowEngineService workflowService;

    private Jwt buildJwt(String sub, String azp, Object scopeClaim) {
        Jwt.Builder builder = Jwt.withTokenValue("test-token-value")
                .header("alg", "RS256")
                .subject(sub)
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(3600));
        if (azp != null) {
            builder.claim("azp", azp);
        }
        if (scopeClaim != null) {
            builder.claim("scope", scopeClaim);
        }
        return builder.build();
    }

    @Test
    void clienteAutorizado_conScopeString_puedeConsultarDefinitions() throws Exception {
        Jwt jwt = buildJwt("poliza-electronica-service", "poliza-electronica-service", "workflow.invoke");
        AbstractAuthenticationToken auth = jwtConverter.convert(jwt);
        assertNotNull(auth);
        assertTrue(auth.getAuthorities().stream().anyMatch(a -> "SCOPE_workflow.invoke".equals(a.getAuthority())));
        assertTrue(auth.getAuthorities().stream().anyMatch(a -> "WORKFLOW_SERVICE_INTERNAL".equals(a.getAuthority())));
        assertTrue(auth.getAuthorities().stream().anyMatch(a -> "ROLE_SERVICE".equals(a.getAuthority())));

        mockMvc.perform(get("/api/v1/workflows/definitions")
                        .param("applicationCode", "POLIZA_ELECTRONICA")
                        .with(SecurityMockMvcRequestPostProcessors.authentication(auth)))
                .andExpect(status().isOk());
    }

    @Test
    void clienteAutorizado_conScopeCollection_puedeConsultarDefinitions() throws Exception {
        Jwt jwt = buildJwt("poliza-electronica-service", null, List.of("workflow.invoke", "audit.read"));
        AbstractAuthenticationToken auth = jwtConverter.convert(jwt);
        assertNotNull(auth);
        assertTrue(auth.getAuthorities().stream().anyMatch(a -> "SCOPE_workflow.invoke".equals(a.getAuthority())));
        assertTrue(auth.getAuthorities().stream().anyMatch(a -> "WORKFLOW_SERVICE_INTERNAL".equals(a.getAuthority())));

        mockMvc.perform(get("/api/v1/workflows/definitions")
                        .param("applicationCode", "POLIZA_ELECTRONICA")
                        .with(SecurityMockMvcRequestPostProcessors.authentication(auth)))
                .andExpect(status().isOk());
    }

    @Test
    void clienteNoAutorizado_conScopeWorkflowInvoke_recibe403() throws Exception {
        Jwt jwt = buildJwt("cliente-desconocido", "cliente-desconocido", "workflow.invoke");
        AbstractAuthenticationToken auth = jwtConverter.convert(jwt);
        assertNotNull(auth);
        assertTrue(auth.getAuthorities().stream().anyMatch(a -> "SCOPE_workflow.invoke".equals(a.getAuthority())));
        assertFalse(auth.getAuthorities().stream().anyMatch(a -> "WORKFLOW_SERVICE_INTERNAL".equals(a.getAuthority())));

        mockMvc.perform(get("/api/v1/workflows/definitions")
                        .param("applicationCode", "POLIZA_ELECTRONICA")
                        .with(SecurityMockMvcRequestPostProcessors.authentication(auth)))
                .andExpect(status().isForbidden());
    }

    @Test
    void clienteAutorizado_sinScopeWorkflowInvoke_recibe403() throws Exception {
        Jwt jwt = buildJwt("poliza-electronica-service", "poliza-electronica-service", "other.scope");
        AbstractAuthenticationToken auth = jwtConverter.convert(jwt);
        assertNotNull(auth);
        assertFalse(auth.getAuthorities().stream().anyMatch(a -> "WORKFLOW_SERVICE_INTERNAL".equals(a.getAuthority())));

        mockMvc.perform(get("/api/v1/workflows/definitions")
                        .param("applicationCode", "POLIZA_ELECTRONICA")
                        .with(SecurityMockMvcRequestPostProcessors.authentication(auth)))
                .andExpect(status().isForbidden());
    }

    @Test
    void tokenUsuarioSinPermisos_recibe403() throws Exception {
        Jwt jwt = buildJwt("usuario.normal", null, "openid profile");
        AbstractAuthenticationToken auth = jwtConverter.convert(jwt);

        mockMvc.perform(get("/api/v1/workflows/definitions")
                        .param("applicationCode", "POLIZA_ELECTRONICA")
                        .with(SecurityMockMvcRequestPostProcessors.authentication(auth)))
                .andExpect(status().isForbidden());
    }

    @Test
    void tokenTecnicoAutorizado_noPuedeCompletarTareaHumana_recibe403() throws Exception {
        WorkflowInstanceDTO instance = workflowService.startInstance(
                StartWorkflowInstanceRequest.builder()
                        .applicationCode("POLIZA_ELECTRONICA")
                        .processDefinitionKey("EVALUACION_PROVEEDORES")
                        .businessKey("REQ-S2S-403-001")
                        .businessEntityType("REQUISICION")
                        .businessEntityId("99101")
                        .costCenterCode("9079")
                        .build(),
                "test_demo");
        String taskId = instance.getActiveTasks().get(0).getTaskId();

        Jwt jwt = buildJwt("poliza-electronica-service", "poliza-electronica-service", "workflow.invoke");
        AbstractAuthenticationToken auth = jwtConverter.convert(jwt);

        mockMvc.perform(post("/api/v1/workflows/tasks/{id}/complete", taskId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"COMPLETE\",\"comment\":\"Intento S2S\"}")
                        .with(SecurityMockMvcRequestPostProcessors.authentication(auth)))
                .andExpect(status().isForbidden());
    }
}
