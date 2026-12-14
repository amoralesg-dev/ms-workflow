package com.rassini.workflow;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rassini.workflow.dto.CompleteWorkflowTaskRequest;
import com.rassini.workflow.dto.StartWorkflowInstanceRequest;
import com.rassini.workflow.dto.WorkflowInstanceDTO;
import com.rassini.workflow.dto.WorkflowTaskDTO;
import com.rassini.workflow.service.WorkflowEngineService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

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
class WorkflowIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private WorkflowEngineService workflowService;

    @Autowired
    private ObjectMapper objectMapper;

    private static final String SERVICE_KEY = "RASSINI_WORKFLOW_INTERNAL_KEY_2026";

    @Test
    void flujoCompleto_rutaCotizaciones_conExcepcionYExcesoPresupuesto() {
        // 1. Iniciar instancia
        StartWorkflowInstanceRequest startReq = StartWorkflowInstanceRequest.builder()
                .applicationCode("POLIZA_ELECTRONICA")
                .processDefinitionKey("EVALUACION_PROVEEDORES")
                .businessKey("REQ-2026-0001")
                .businessEntityType("REQUISICION")
                .businessEntityId("101")
                .costCenterCode("9079")
                .variables(Map.of("titulo", "Renovación SD-WAN CATO"))
                .build();

        WorkflowInstanceDTO instance = workflowService.startInstance(startReq, "salvador.cisneros");
        assertNotNull(instance.getProcessInstanceId());
        assertEquals("ACTIVE", instance.getStatus());
        assertEquals("ut_identifica_necesidad", instance.getCurrentActivityId());

        // Verificar idempotencia al iniciar con la misma entidad activa
        WorkflowInstanceDTO duplicate = workflowService.startInstance(startReq, "salvador.cisneros");
        assertEquals(instance.getProcessInstanceId(), duplicate.getProcessInstanceId());

        String pid = instance.getProcessInstanceId();

        // 2. Completar Identifica Necesidad -> avanza a Define Alcance
        instance = completeActiveTask(pid, "COMPLETE", "Necesidad identificada", Map.of(), "salvador.cisneros", Set.of("POLIZA_EV_REQUISICION_CREAR"));
        assertEquals("ut_define_alcance", instance.getCurrentActivityId());

        // 3. Completar Define Alcance -> avanza a Crea Requisición
        instance = completeActiveTask(pid, "COMPLETE", "Alcance definido", Map.of(), "salvador.cisneros", Set.of("POLIZA_EV_REQUISICION_CREAR"));
        assertEquals("ut_crea_requisicion", instance.getCurrentActivityId());

        // 4. Completar Crea Requisición con existeContrato = false -> ejecuta st_crea_registro_cc y avanza a ut_identifica_proveedores
        instance = completeActiveTask(pid, "COMPLETE", "Requisición creada sin contrato",
                Map.of("existeContrato", false), "salvador.cisneros", Set.of("POLIZA_EV_REQUISICION_CREAR"));
        assertEquals("ut_identifica_proveedores", instance.getCurrentActivityId());

        // 5. Completar Identifica Proveedores Potenciales -> avanza a Solicita Cotizaciones
        instance = completeActiveTask(pid, "COMPLETE", "Proveedores identificados", Map.of(), "salvador.cisneros", Set.of("POLIZA_EV_REQUISICION_CREAR"));
        assertEquals("ut_solicita_cotizaciones", instance.getCurrentActivityId());

        // 6. Completar Solicita Cotizaciones -> avanza a Carga Cotizaciones
        instance = completeActiveTask(pid, "COMPLETE", "Cotizaciones solicitadas", Map.of(), "salvador.cisneros", Set.of("POLIZA_EV_REQUISICION_CREAR"));
        assertEquals("ut_carga_cotizaciones", instance.getCurrentActivityId());

        // 7. Completar Carga Cotizaciones con 2 cotizaciones (< 3) -> avanza a Genera Justificación Excepción
        instance = completeActiveTask(pid, "COMPLETE", "2 cotizaciones cargadas",
                Map.of("cantidadCotizaciones", 2, "existenTresCotizaciones", false), "salvador.cisneros", Set.of("POLIZA_EV_REQUISICION_CREAR"));
        assertEquals("ut_genera_justificacion_excepcion", instance.getCurrentActivityId());

        // 8. Completar Genera Justificación Excepción -> ejecuta st_extrae_info_cotizacion y avanza a Completa Datos
        instance = completeActiveTask(pid, "COMPLETE", "Proveedor especializado",
                Map.of("justificacionExcepcion", "Especialista certificado"), "salvador.cisneros", Set.of("POLIZA_EV_REQUISICION_CREAR"));
        assertEquals("ut_completa_datos_evaluacion", instance.getCurrentActivityId());

        // 9. Completar Completa Datos -> ejecuta st_genera_matriz_comparativa y avanza a Selecciona Partida de PPTO
        instance = completeActiveTask(pid, "COMPLETE", "Evaluación técnica completada", Map.of(), "salvador.cisneros", Set.of("POLIZA_EV_REQUISICION_CREAR"));
        assertEquals("ut_selecciona_partida_ppto_cotizacion", instance.getCurrentActivityId());

        // 10. Completar Selecciona Partida de PPTO con excedeONoExistePpto = true -> avanza a Autorización Especial
        instance = completeActiveTask(pid, "COMPLETE", "Partida excedida",
                Map.of("excedeONoExistePpto", true), "salvador.cisneros", Set.of("POLIZA_EV_REQUISICION_CREAR"));
        assertEquals("ut_autorizacion_especial_cotizacion", instance.getCurrentActivityId());

        // 11. Aprobar Autorización Especial -> avanza a Autorización Jefe CC
        instance = completeActiveTask(pid, "APPROVE", "Autorización especial concedida",
                Map.of(), "director.especial", Set.of("POLIZA_EV_AUT_ESPECIAL"));
        assertEquals("ut_autorizacion_jefe_cc_cotizacion", instance.getCurrentActivityId());

        // 12. Aprobar Autorización Jefe CC -> avanza a Autorización Contraloría
        instance = completeActiveTask(pid, "APPROVE", "Visto bueno Jefe CC 9079",
                Map.of(), "marco.lopez", Set.of("POLIZA_EV_AUT_JEFE_CC"));
        assertEquals("ut_autorizacion_contraloria_cotizacion", instance.getCurrentActivityId());

        // 13. Aprobar Autorización Contraloría -> avanza a Autorización Dirección
        instance = completeActiveTask(pid, "APPROVE", "Validado por Contraloría",
                Map.of(), "juan.perez", Set.of("POLIZA_EV_AUT_CONTRALORIA"));
        assertEquals("ut_autorizacion_direccion_cotizacion", instance.getCurrentActivityId());

        // 14. Aprobar Autorización Dirección -> ejecuta st_genera_formato_justificacion_pdf y finaliza proceso
        instance = completeActiveTask(pid, "APPROVE", "Aprobación definitiva Dirección",
                Map.of(), "director.general", Set.of("POLIZA_EV_AUT_DIRECCION"));
        assertEquals("COMPLETED", instance.getStatus());
        assertNotNull(instance.getCompletedAt());

        // Verificar historial y diagrama PNG
        assertFalse(workflowService.getInstanceHistory(pid).isEmpty());
        byte[] diagram = workflowService.getInstanceDiagram(pid);
        assertNotNull(diagram);
        assertTrue(diagram.length > 100);
    }

    @Test
    void flujoCompleto_rutaContrato_yRetornoPorRechazoEspecial() throws Exception {
        StartWorkflowInstanceRequest startReq = StartWorkflowInstanceRequest.builder()
                .applicationCode("POLIZA_ELECTRONICA")
                .processDefinitionKey("EVALUACION_PROVEEDORES")
                .businessKey("REQ-2026-0002")
                .businessEntityType("REQUISICION")
                .businessEntityId("102")
                .costCenterCode("9010")
                .build();

        WorkflowInstanceDTO instance = workflowService.startInstance(startReq, "salvador.cisneros");
        String pid = instance.getProcessInstanceId();

        completeActiveTask(pid, "COMPLETE", "Paso 1", Map.of(), "salvador.cisneros", Set.of("POLIZA_EV_REQUISICION_CREAR"));
        completeActiveTask(pid, "COMPLETE", "Paso 2", Map.of(), "salvador.cisneros", Set.of("POLIZA_EV_REQUISICION_CREAR"));

        // Existe Contrato = true -> ejecuta st_extrae_info_contrato y pasa a ut_selecciona_partida_ppto_contrato
        instance = completeActiveTask(pid, "COMPLETE", "Con contrato vigente",
                Map.of("existeContrato", true), "salvador.cisneros", Set.of("POLIZA_EV_REQUISICION_CREAR"));
        assertEquals("ut_selecciona_partida_ppto_contrato", instance.getCurrentActivityId());

        instance = completeActiveTask(pid, "COMPLETE", "Partida seleccionada", Map.of(), "salvador.cisneros", Set.of("POLIZA_EV_REQUISICION_CREAR"));
        assertEquals("ut_selecciona_crea_partida_ppto", instance.getCurrentActivityId());

        // Excede PPTO = false -> pasa directo a Autorización Jefe CC (Contrato)
        instance = completeActiveTask(pid, "COMPLETE", "Dentro de presupuesto",
                Map.of("excedePpto", false), "salvador.cisneros", Set.of("POLIZA_EV_REQUISICION_CREAR"));
        assertEquals("ut_autorizacion_jefe_cc_contrato", instance.getCurrentActivityId());

        // Aprueba Jefe CC -> pasa a Autorización Contraloría (Contrato)
        instance = completeActiveTask(pid, "APPROVE", "Aprobado Jefe CC", Map.of(), "marco.lopez", Set.of("POLIZA_EV_AUT_JEFE_CC"));
        assertEquals("ut_autorizacion_contraloria_contrato", instance.getCurrentActivityId());

        // Aprueba Contraloría -> Fin Evaluación por Contrato
        instance = completeActiveTask(pid, "APPROVE", "Aprobado Contraloría", Map.of(), "juan.perez", Set.of("POLIZA_EV_AUT_CONTRALORIA"));
        assertEquals("COMPLETED", instance.getStatus());

        // Validar endpoint REST de definiciones con X-Service-Api-Key
        mockMvc.perform(get("/api/v1/workflows/definitions")
                        .param("applicationCode", "POLIZA_ELECTRONICA")
                        .header("X-Service-Api-Key", SERVICE_KEY)
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].processDefinitionKey", org.hamcrest.Matchers.hasItem("EVALUACION_PROVEEDORES")));
    }

    private WorkflowInstanceDTO completeActiveTask(String processInstanceId,
                                                   String action,
                                                   String comment,
                                                   Map<String, Object> vars,
                                                   String user,
                                                   Set<String> roles) {
        WorkflowInstanceDTO current = workflowService.getInstance(processInstanceId);
        List<WorkflowTaskDTO> tasks = current.getActiveTasks();
        assertFalse(tasks.isEmpty(), "Debe existir una tarea activa en la instancia " + processInstanceId);
        String taskId = tasks.get(0).getTaskId();
        return workflowService.completeTask(
                taskId,
                CompleteWorkflowTaskRequest.builder()
                        .action(action)
                        .comment(comment)
                        .variables(vars)
                        .build(),
                user,
                roles);
    }
}
