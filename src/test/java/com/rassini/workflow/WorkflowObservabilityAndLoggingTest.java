package com.rassini.workflow;

import com.rassini.workflow.security.CorrelationIdFilter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@ExtendWith(OutputCaptureExtension.class)
class WorkflowObservabilityAndLoggingTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void sinHeader_generaCorrelationId_registra401EnLog_yLimpiaMdc(CapturedOutput output) throws Exception {
        MvcResult result = mockMvc.perform(get("/api/v1/workflows/definitions"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().exists(CorrelationIdFilter.CORRELATION_ID_HEADER))
                .andReturn();

        String generatedId = result.getResponse().getHeader(CorrelationIdFilter.CORRELATION_ID_HEADER);
        assertNotNull(generatedId);
        assertFalse(generatedId.isBlank());
        assertTrue(result.getResponse().getContentAsString().contains(generatedId));

        // Verificar presencia en logs con formato [correlationId=...] y HTTP 401
        String logs = output.getOut();
        assertTrue(logs.contains("[correlationId=" + generatedId + "]"),
                "El correlationId generado debe aparecer en el log");
        assertTrue(logs.contains("Rechazo de seguridad HTTP 401 GET /api/v1/workflows/definitions"),
                "Debe registrarse WARN de rechazo HTTP 401");

        // Verificar limpieza del MDC al finalizar la peticion
        assertNull(MDC.get(CorrelationIdFilter.MDC_KEY), "El MDC debe limpiarse al finalizar la peticion");
    }

    @Test
    void conHeaderExplicito_reutilizaCorrelationId_registra401_yNoExponeJwt(CapturedOutput output) throws Exception {
        String explicitId = "obs-test-401-20261130";
        String fakeJwtSecret = "Bearer eyJhbGciOiJSUzI1NiJ9.eyJzdWIiOiJ0ZXN0In0.SUPER_SECRET_SIGNATURE_XYZ";

        MvcResult result = mockMvc.perform(get("/api/v1/workflows/definitions")
                        .header(CorrelationIdFilter.CORRELATION_ID_HEADER, explicitId)
                        .header("Authorization", fakeJwtSecret))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(CorrelationIdFilter.CORRELATION_ID_HEADER, explicitId))
                .andReturn();

        assertTrue(result.getResponse().getContentAsString().contains(explicitId));

        String logs = output.getOut();
        assertTrue(logs.contains("[correlationId=" + explicitId + "]"),
                "El correlationId explicito debe aparecer en el log");
        assertTrue(logs.contains("Rechazo de seguridad HTTP 401 GET /api/v1/workflows/definitions"));
        assertFalse(logs.contains("SUPER_SECRET_SIGNATURE_XYZ"),
                "Nunca debe registrarse el JWT ni el header Authorization en logs");
        assertNull(MDC.get(CorrelationIdFilter.MDC_KEY));
    }

    @Test
    void accesoDenegado403_registraWarnConCorrelationId_yLimpiaMdc(CapturedOutput output) throws Exception {
        String explicitId = "obs-test-403-20261130";

        MvcResult result = mockMvc.perform(get("/api/v1/workflows/definitions")
                        .header(CorrelationIdFilter.CORRELATION_ID_HEADER, explicitId)
                        .with(SecurityMockMvcRequestPostProcessors.jwt()
                                .jwt(j -> j.subject("usuario.sin.permisos"))))
                .andExpect(status().isForbidden())
                .andExpect(header().string(CorrelationIdFilter.CORRELATION_ID_HEADER, explicitId))
                .andReturn();

        assertTrue(result.getResponse().getContentAsString().contains(explicitId));

        String logs = output.getOut();
        assertTrue(logs.contains("[correlationId=" + explicitId + "]"),
                "El correlationId de 403 debe aparecer en el log");
        assertTrue(logs.contains("Rechazo de seguridad HTTP 403 GET /api/v1/workflows/definitions"));
        assertNull(MDC.get(CorrelationIdFilter.MDC_KEY));
    }
}
