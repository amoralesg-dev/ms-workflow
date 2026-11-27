package com.rassini.workflow.controller;

import com.rassini.workflow.dto.CompleteWorkflowTaskRequest;
import com.rassini.workflow.dto.StartWorkflowInstanceRequest;
import com.rassini.workflow.dto.WorkflowDefinitionDTO;
import com.rassini.workflow.dto.WorkflowHistoryItemDTO;
import com.rassini.workflow.dto.WorkflowInstanceDTO;
import com.rassini.workflow.dto.WorkflowNotificationDTO;
import com.rassini.workflow.dto.WorkflowTaskDTO;
import com.rassini.workflow.service.WorkflowEngineService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/v1/workflows")
@RequiredArgsConstructor
@Tag(name = "Workflows Corporativos", description = "API REST genérica de administración y ejecución de workflows BPMN 2.0")
public class WorkflowController {

    private final WorkflowEngineService workflowService;

    @Operation(summary = "Consultar definiciones BPMN autorizadas")
    @PreAuthorize("hasAnyAuthority('WORKFLOW_INSTANCIA_VER', 'WORKFLOW_SERVICE_INTERNAL', 'POLIZA_BANDEJA_VER', 'POLIZA_EV_REQUISICION_VER_DETALLE')")
    @GetMapping("/definitions")
    public ResponseEntity<List<WorkflowDefinitionDTO>> listDefinitions(
            @RequestParam(required = false) String applicationCode) {
        return ResponseEntity.ok(workflowService.listDefinitions(applicationCode));
    }

    @Operation(summary = "Iniciar instancia de proceso BPMN")
    @PreAuthorize("hasAnyAuthority('WORKFLOW_INSTANCIA_INICIAR', 'WORKFLOW_SERVICE_INTERNAL', 'POLIZA_EV_REQUISICION_CREAR')")
    @PostMapping("/instances")
    public ResponseEntity<WorkflowInstanceDTO> startInstance(
            @Valid @RequestBody StartWorkflowInstanceRequest request,
            Authentication authentication) {
        String user = authentication != null ? authentication.getName() : "solicitante";
        return ResponseEntity.status(HttpStatus.CREATED).body(workflowService.startInstance(request, user));
    }

    @Operation(summary = "Consultar instancias por aplicación y entidad de negocio")
    @PreAuthorize("hasAnyAuthority('WORKFLOW_INSTANCIA_VER', 'WORKFLOW_SERVICE_INTERNAL', 'POLIZA_BANDEJA_VER', 'POLIZA_EV_REQUISICION_VER_DETALLE')")
    @GetMapping("/instances")
    public ResponseEntity<List<WorkflowInstanceDTO>> listInstances(
            @RequestParam String applicationCode,
            @RequestParam(required = false) String businessEntityType,
            @RequestParam(required = false) String businessEntityId) {
        return ResponseEntity.ok(workflowService.listInstancesByEntity(applicationCode, businessEntityType, businessEntityId));
    }

    @Operation(summary = "Consultar detalle de instancia de proceso")
    @PreAuthorize("hasAnyAuthority('WORKFLOW_INSTANCIA_VER', 'WORKFLOW_SERVICE_INTERNAL', 'POLIZA_BANDEJA_VER', 'POLIZA_EV_REQUISICION_VER_DETALLE')")
    @GetMapping("/instances/{id}")
    public ResponseEntity<WorkflowInstanceDTO> getInstance(@PathVariable("id") String processInstanceId) {
        return ResponseEntity.ok(workflowService.getInstance(processInstanceId));
    }

    @Operation(summary = "Consultar historial completo de actividades y participantes de una instancia")
    @PreAuthorize("hasAnyAuthority('WORKFLOW_INSTANCIA_VER', 'WORKFLOW_SERVICE_INTERNAL', 'POLIZA_BANDEJA_VER', 'POLIZA_EV_REQUISICION_VER_DETALLE')")
    @GetMapping("/instances/{id}/history")
    public ResponseEntity<List<WorkflowHistoryItemDTO>> getInstanceHistory(@PathVariable("id") String processInstanceId) {
        return ResponseEntity.ok(workflowService.getInstanceHistory(processInstanceId));
    }

    @Operation(summary = "Consultar representación gráfica PNG de la instancia del proceso")
    @PreAuthorize("hasAnyAuthority('WORKFLOW_INSTANCIA_VER', 'WORKFLOW_SERVICE_INTERNAL', 'POLIZA_BANDEJA_VER', 'POLIZA_EV_REQUISICION_VER_DETALLE')")
    @GetMapping(value = "/instances/{id}/diagram", produces = MediaType.IMAGE_PNG_VALUE)
    public ResponseEntity<byte[]> getInstanceDiagram(@PathVariable("id") String processInstanceId) {
        return ResponseEntity.ok()
                .contentType(MediaType.IMAGE_PNG)
                .body(workflowService.getInstanceDiagram(processInstanceId));
    }

    @Operation(summary = "Consultar representación XML BPMN 2.0 de la instancia del proceso")
    @PreAuthorize("hasAnyAuthority('WORKFLOW_INSTANCIA_VER', 'WORKFLOW_SERVICE_INTERNAL', 'POLIZA_BANDEJA_VER', 'POLIZA_EV_REQUISICION_VER_DETALLE')")
    @GetMapping(value = "/instances/{id}/xml", produces = MediaType.APPLICATION_XML_VALUE)
    public ResponseEntity<String> getInstanceXml(@PathVariable("id") String processInstanceId) {
        return ResponseEntity.ok(workflowService.getInstanceBpmnXml(processInstanceId));
    }

    @Operation(summary = "Consultar mis tareas pendientes según usuario, rol y centro de costos")
    @PreAuthorize("hasAnyAuthority('WORKFLOW_TAREA_VER', 'WORKFLOW_SERVICE_INTERNAL', 'POLIZA_BANDEJA_VER')")
    @GetMapping("/tasks/my-tasks")
    public ResponseEntity<List<WorkflowTaskDTO>> getMyTasks(
            @RequestParam(required = false) String costCenterCode,
            @RequestParam(required = false) String applicationCode,
            Authentication authentication) {
        String user = authentication != null ? authentication.getName() : "solicitante";
        Set<String> roles = extractRoles(authentication);
        return ResponseEntity.ok(workflowService.getMyTasks(user, roles, costCenterCode, applicationCode));
    }

    @Operation(summary = "Consultar detalle de una tarea humana")
    @PreAuthorize("hasAnyAuthority('WORKFLOW_TAREA_VER', 'WORKFLOW_SERVICE_INTERNAL', 'POLIZA_BANDEJA_VER')")
    @GetMapping("/tasks/{id}")
    public ResponseEntity<WorkflowTaskDTO> getTaskDetail(@PathVariable("id") String taskId) {
        return ResponseEntity.ok(workflowService.getTaskDetail(taskId));
    }

    @Operation(summary = "Reclamar una tarea disponible para el usuario autenticado")
    @PreAuthorize("hasAnyAuthority('WORKFLOW_TAREA_COMPLETAR', 'WORKFLOW_SERVICE_INTERNAL', 'POLIZA_BANDEJA_AUTORIZAR')")
    @PostMapping("/tasks/{id}/claim")
    public ResponseEntity<WorkflowTaskDTO> claimTask(
            @PathVariable("id") String taskId,
            Authentication authentication) {
        String user = authentication != null ? authentication.getName() : "solicitante";
        Set<String> roles = extractRoles(authentication);
        return ResponseEntity.ok(workflowService.claimTask(taskId, user, roles));
    }

    @Operation(summary = "Completar o ejecutar acción autorizada sobre una tarea")
    @PreAuthorize("hasAnyAuthority('WORKFLOW_TAREA_COMPLETAR', 'WORKFLOW_SERVICE_INTERNAL', 'POLIZA_BANDEJA_AUTORIZAR')")
    @PostMapping("/tasks/{id}/complete")
    public ResponseEntity<WorkflowInstanceDTO> completeTask(
            @PathVariable("id") String taskId,
            @Valid @RequestBody CompleteWorkflowTaskRequest request,
            Authentication authentication) {
        String user = authentication != null ? authentication.getName() : "solicitante";
        Set<String> roles = extractRoles(authentication);
        return ResponseEntity.ok(workflowService.completeTask(taskId, request, user, roles));
    }

    @Operation(summary = "Consultar notificaciones de workflow del usuario")
    @PreAuthorize("hasAnyAuthority('WORKFLOW_TAREA_VER', 'WORKFLOW_SERVICE_INTERNAL', 'POLIZA_BANDEJA_VER')")
    @GetMapping("/notifications")
    public ResponseEntity<List<WorkflowNotificationDTO>> getNotifications(Authentication authentication) {
        String user = authentication != null ? authentication.getName() : "solicitante";
        Set<String> roles = extractRoles(authentication);
        return ResponseEntity.ok(workflowService.getMyNotifications(user, roles));
    }

    private Set<String> extractRoles(Authentication authentication) {
        if (authentication == null || authentication.getAuthorities() == null) {
            return Set.of("ROLE_SOLICITANTE");
        }
        return authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .collect(Collectors.toSet());
    }
}
