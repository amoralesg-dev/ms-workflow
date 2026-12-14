package com.rassini.workflow.controller;

import com.rassini.workflow.dto.CancelSubstitutionRequest;
import com.rassini.workflow.dto.CreateSubstitutionRequest;
import com.rassini.workflow.dto.WorkflowApproverSubstitutionDTO;
import com.rassini.workflow.dto.WorkflowTaskDelegationDTO;
import com.rassini.workflow.entity.WorkflowTaskActionLog;
import com.rassini.workflow.repository.WorkflowTaskActionLogRepository;
import com.rassini.workflow.service.WorkflowSubstitutionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/workflows/substitutions")
@RequiredArgsConstructor
@Tag(name = "Suplencias Programadas", description = "Administración de suplencias programadas de aprobadores (S02-10)")
public class WorkflowSubstitutionController {

    private final WorkflowSubstitutionService substitutionService;
    private final WorkflowTaskActionLogRepository actionLogRepository;

    @Operation(summary = "Crear una suplencia programada para el usuario autenticado (sin requerir WORKFLOW_ADMIN)")
    @PreAuthorize("hasAnyAuthority('WORKFLOW_TAREA_COMPLETAR', 'WORKFLOW_TAREA_VER', 'POLIZA_BANDEJA_VER', 'POLIZA_BANDEJA_AUTORIZAR', 'WORKFLOW_ADMIN', 'WORKFLOW_SERVICE_INTERNAL')")
    @PostMapping
    public ResponseEntity<WorkflowApproverSubstitutionDTO> createSubstitution(
            @Valid @RequestBody CreateSubstitutionRequest request,
            Authentication authentication) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(substitutionService.createSubstitution(request, authentication.getName()));
    }

    @Operation(summary = "Consultar historial y suplencias programadas/activas del usuario autenticado")
    @PreAuthorize("hasAnyAuthority('WORKFLOW_TAREA_COMPLETAR', 'WORKFLOW_TAREA_VER', 'POLIZA_BANDEJA_VER', 'POLIZA_BANDEJA_AUTORIZAR', 'WORKFLOW_ADMIN', 'WORKFLOW_SERVICE_INTERNAL')")
    @GetMapping("/my")
    public ResponseEntity<List<WorkflowApproverSubstitutionDTO>> getMySubstitutions(Authentication authentication) {
        return ResponseEntity.ok(substitutionService.getMySubstitutions(authentication.getName()));
    }

    @Operation(summary = "Consultar suplencia vigente actual del usuario autenticado")
    @PreAuthorize("hasAnyAuthority('WORKFLOW_TAREA_COMPLETAR', 'WORKFLOW_TAREA_VER', 'POLIZA_BANDEJA_VER', 'POLIZA_BANDEJA_AUTORIZAR', 'WORKFLOW_ADMIN', 'WORKFLOW_SERVICE_INTERNAL')")
    @GetMapping("/my/active")
    public ResponseEntity<WorkflowApproverSubstitutionDTO> getMyActiveSubstitution(
            @RequestParam(required = false) String applicationCode,
            @RequestParam(required = false) String processDefinitionKey,
            Authentication authentication) {
        WorkflowApproverSubstitutionDTO active = substitutionService.getMyActiveSubstitution(
                authentication.getName(), applicationCode, processDefinitionKey);
        return active != null ? ResponseEntity.ok(active) : ResponseEntity.noContent().build();
    }

    @Operation(summary = "Cancelar anticipadamente una suplencia del usuario autenticado")
    @PreAuthorize("hasAnyAuthority('WORKFLOW_TAREA_COMPLETAR', 'WORKFLOW_TAREA_VER', 'POLIZA_BANDEJA_VER', 'POLIZA_BANDEJA_AUTORIZAR', 'WORKFLOW_ADMIN', 'WORKFLOW_SERVICE_INTERNAL')")
    @PatchMapping("/{id}/cancel")
    public ResponseEntity<WorkflowApproverSubstitutionDTO> cancelSubstitution(
            @PathVariable("id") Long id,
            @Valid @RequestBody CancelSubstitutionRequest request,
            Authentication authentication) {
        return ResponseEntity.ok(substitutionService.cancelSubstitution(id, request, authentication.getName()));
    }

    @Operation(summary = "Consultar tareas activas recibidas por suplencia por el usuario autenticado")
    @PreAuthorize("hasAnyAuthority('WORKFLOW_TAREA_COMPLETAR', 'WORKFLOW_TAREA_VER', 'POLIZA_BANDEJA_VER', 'POLIZA_BANDEJA_AUTORIZAR', 'WORKFLOW_ADMIN', 'WORKFLOW_SERVICE_INTERNAL')")
    @GetMapping("/received-tasks")
    public ResponseEntity<List<WorkflowTaskDelegationDTO>> getReceivedTasks(Authentication authentication) {
        return ResponseEntity.ok(substitutionService.getTasksReceivedBySubstitution(authentication.getName()));
    }

    @Operation(summary = "Consultar historial de decisiones ejecutadas por el usuario autenticado (Aprobadas, Rechazadas, Devueltas)")
    @PreAuthorize("hasAnyAuthority('WORKFLOW_TAREA_COMPLETAR', 'WORKFLOW_TAREA_VER', 'POLIZA_BANDEJA_VER', 'POLIZA_BANDEJA_AUTORIZAR', 'WORKFLOW_ADMIN', 'WORKFLOW_SERVICE_INTERNAL')")
    @GetMapping("/my-decisions")
    public ResponseEntity<List<WorkflowTaskActionLog>> getMyDecisions(Authentication authentication) {
        return ResponseEntity.ok(actionLogRepository.findByPerformedByOrderByCreatedAtDesc(authentication.getName()));
    }
}
