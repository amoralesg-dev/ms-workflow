package com.rassini.workflow.controller;

import com.rassini.workflow.entity.WorkflowNotificationDeliveryLog;
import com.rassini.workflow.entity.WorkflowNotificationOutbox;
import com.rassini.workflow.entity.WorkflowNotificationRule;
import com.rassini.workflow.entity.WorkflowNotificationTemplate;
import com.rassini.workflow.notification.CorporateNotificationService;
import com.rassini.workflow.notification.NotificationChannel;
import com.rassini.workflow.notification.WorkflowNotificationEventType;
import com.rassini.workflow.repository.WorkflowNotificationDeliveryLogRepository;
import com.rassini.workflow.repository.WorkflowNotificationOutboxRepository;
import com.rassini.workflow.repository.WorkflowNotificationRuleRepository;
import com.rassini.workflow.repository.WorkflowNotificationTemplateRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/workflows/notifications/config")
@RequiredArgsConstructor
@Tag(name = "Workflow Notifications Config", description = "Configuración multiaplicación de reglas, plantillas y outbox (IN_APP y EMAIL)")
public class WorkflowNotificationConfigController {

    private final WorkflowNotificationRuleRepository ruleRepository;
    private final WorkflowNotificationTemplateRepository templateRepository;
    private final WorkflowNotificationOutboxRepository outboxRepository;
    private final WorkflowNotificationDeliveryLogRepository deliveryLogRepository;
    private final CorporateNotificationService corporateNotificationService;

    @GetMapping("/rules")
    @PreAuthorize("hasAnyAuthority('WORKFLOW_ADMIN', 'WORKFLOW_SERVICE_INTERNAL')")
    @Operation(summary = "Listar reglas de notificación por aplicación")
    public ResponseEntity<List<WorkflowNotificationRule>> listRules(@RequestParam String applicationCode) {
        return ResponseEntity.ok(ruleRepository.findByApplicationCodeOrderByEventTypeAsc(applicationCode));
    }

    @PostMapping("/rules")
    @PreAuthorize("hasAnyAuthority('WORKFLOW_ADMIN', 'WORKFLOW_SERVICE_INTERNAL')")
    @Operation(summary = "Crear regla de notificación (solo canales IN_APP o EMAIL)")
    public ResponseEntity<WorkflowNotificationRule> createRule(@RequestBody WorkflowNotificationRule request) {
        NotificationChannel ch = NotificationChannel.fromString(request.getChannel());
        WorkflowNotificationEventType evt = WorkflowNotificationEventType.valueOf(request.getEventType().trim().toUpperCase());
        LocalDateTime now = LocalDateTime.now();
        WorkflowNotificationRule saved = ruleRepository.save(WorkflowNotificationRule.builder()
                .applicationCode(request.getApplicationCode().trim().toUpperCase())
                .processDefinitionKey(request.getProcessDefinitionKey())
                .taskDefinitionKey(request.getTaskDefinitionKey())
                .eventType(evt.name())
                .channel(ch.name())
                .recipientStrategy(request.getRecipientStrategy() != null ? request.getRecipientStrategy() : "ASSIGNEE_OR_GROUP")
                .templateCode(request.getTemplateCode())
                .enabled(request.isEnabled())
                .dueSoonHours(request.getDueSoonHours())
                .createdAt(now)
                .updatedAt(now)
                .build());
        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

    @GetMapping("/templates")
    @PreAuthorize("hasAnyAuthority('WORKFLOW_ADMIN', 'WORKFLOW_SERVICE_INTERNAL')")
    @Operation(summary = "Listar plantillas de notificación por aplicación")
    public ResponseEntity<List<WorkflowNotificationTemplate>> listTemplates(@RequestParam String applicationCode) {
        return ResponseEntity.ok(templateRepository.findByApplicationCodeOrderByTemplateCodeAsc(applicationCode));
    }

    @PostMapping("/templates")
    @PreAuthorize("hasAnyAuthority('WORKFLOW_ADMIN', 'WORKFLOW_SERVICE_INTERNAL')")
    @Operation(summary = "Crear plantilla de notificación (solo canales IN_APP o EMAIL)")
    public ResponseEntity<WorkflowNotificationTemplate> createTemplate(@RequestBody WorkflowNotificationTemplate request) {
        NotificationChannel ch = NotificationChannel.fromString(request.getChannel());
        LocalDateTime now = LocalDateTime.now();
        WorkflowNotificationTemplate saved = templateRepository.save(WorkflowNotificationTemplate.builder()
                .templateCode(request.getTemplateCode().trim().toUpperCase())
                .applicationCode(request.getApplicationCode() != null ? request.getApplicationCode().trim().toUpperCase() : null)
                .channel(ch.name())
                .subjectTemplate(request.getSubjectTemplate())
                .bodyTemplate(request.getBodyTemplate())
                .active(request.isActive())
                .createdAt(now)
                .updatedAt(now)
                .build());
        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

    @GetMapping("/outbox")
    @PreAuthorize("hasAnyAuthority('WORKFLOW_ADMIN', 'WORKFLOW_SERVICE_INTERNAL')")
    @Operation(summary = "Consultar outbox de notificaciones por aplicación")
    public ResponseEntity<List<WorkflowNotificationOutbox>> listOutbox(@RequestParam String applicationCode) {
        return ResponseEntity.ok(outboxRepository.findByApplicationCodeOrderByCreatedAtDesc(applicationCode));
    }

    @GetMapping("/outbox/{id}/deliveries")
    @PreAuthorize("hasAnyAuthority('WORKFLOW_ADMIN', 'WORKFLOW_SERVICE_INTERNAL')")
    @Operation(summary = "Consultar auditoría de intentos de entrega de un registro outbox")
    public ResponseEntity<List<WorkflowNotificationDeliveryLog>> listDeliveries(@PathVariable Long id) {
        return ResponseEntity.ok(deliveryLogRepository.findByOutboxIdOrderByAttemptNumberAsc(id));
    }

    @PostMapping("/outbox/process")
    @PreAuthorize("hasAnyAuthority('WORKFLOW_ADMIN', 'WORKFLOW_SERVICE_INTERNAL')")
    @Operation(summary = "Ejecutar barrido manual de outbox pendiente/reintentos")
    public ResponseEntity<Map<String, Integer>> processOutbox() {
        return ResponseEntity.ok(Map.of("processed", corporateNotificationService.processPendingOutbox()));
    }
}
