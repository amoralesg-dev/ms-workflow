package com.rassini.workflow.notification;

import com.rassini.workflow.entity.WorkflowNotificationDeliveryLog;
import com.rassini.workflow.entity.WorkflowNotificationOutbox;
import com.rassini.workflow.entity.WorkflowNotificationRule;
import com.rassini.workflow.entity.WorkflowNotificationTemplate;
import com.rassini.workflow.repository.WorkflowInstanceLinkRepository;
import com.rassini.workflow.repository.WorkflowNotificationDeliveryLogRepository;
import com.rassini.workflow.repository.WorkflowNotificationOutboxRepository;
import com.rassini.workflow.repository.WorkflowNotificationRuleRepository;
import com.rassini.workflow.repository.WorkflowNotificationTemplateRepository;
import lombok.extern.slf4j.Slf4j;
import org.flowable.engine.TaskService;
import org.flowable.task.api.Task;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.*;

@Slf4j
@Service
public class CorporateNotificationService {

    private final WorkflowNotificationRuleRepository ruleRepository;
    private final WorkflowNotificationTemplateRepository templateRepository;
    private final WorkflowNotificationOutboxRepository outboxRepository;
    private final WorkflowNotificationDeliveryLogRepository deliveryLogRepository;
    private final WorkflowInstanceLinkRepository instanceLinkRepository;
    private final TaskService taskService;
    private final NotificationTemplateRenderer templateRenderer;
    private final NotificationDeepLinkBuilder deepLinkBuilder;
    private final ApplicationEventPublisher eventPublisher;
    private final Map<NotificationChannel, NotificationChannelDispatcher> dispatchers;

    public CorporateNotificationService(
            WorkflowNotificationRuleRepository ruleRepository,
            WorkflowNotificationTemplateRepository templateRepository,
            WorkflowNotificationOutboxRepository outboxRepository,
            WorkflowNotificationDeliveryLogRepository deliveryLogRepository,
            WorkflowInstanceLinkRepository instanceLinkRepository,
            TaskService taskService,
            NotificationTemplateRenderer templateRenderer,
            NotificationDeepLinkBuilder deepLinkBuilder,
            ApplicationEventPublisher eventPublisher,
            List<NotificationChannelDispatcher> dispatcherList) {
        this.ruleRepository = ruleRepository;
        this.templateRepository = templateRepository;
        this.outboxRepository = outboxRepository;
        this.deliveryLogRepository = deliveryLogRepository;
        this.instanceLinkRepository = instanceLinkRepository;
        this.taskService = taskService;
        this.templateRenderer = templateRenderer;
        this.deepLinkBuilder = deepLinkBuilder;
        this.eventPublisher = eventPublisher;
        this.dispatchers = new EnumMap<>(NotificationChannel.class);
        for (NotificationChannelDispatcher d : dispatcherList) {
            this.dispatchers.put(d.channel(), d);
        }
    }

    public record OutboxReadyEvent(Long outboxId) {}

    /**
     * Evalúa reglas por aplicación/proceso/tarea/evento y encola registros en Transactional Outbox
     * dentro de la transacción de negocio actual. El despacho efectivo ocurre solo en AFTER_COMMIT.
     */
    @Transactional
    public List<Long> enqueueEvent(WorkflowNotificationDomainEvent event) {
        if (event == null || event.getApplicationCode() == null || event.getEventType() == null) {
            return List.of();
        }
        List<WorkflowNotificationRule> rules = ruleRepository
                .findByApplicationCodeAndEventTypeAndEnabledTrue(
                        event.getApplicationCode(), event.getEventType().name())
                .stream()
                .filter(r -> matchesRule(r, event))
                .toList();

        if (rules.isEmpty()) {
            return List.of();
        }

        Map<String, Object> ctx = buildTemplateContext(event);
        String actionUrl = deepLinkBuilder.buildTaskUrl(
                event.getApplicationCode(), event.getProcessInstanceId(), event.getTaskId());
        ctx.put("actionUrl", actionUrl);

        List<Long> createdIds = new ArrayList<>();
        LocalDateTime now = LocalDateTime.now();

        for (WorkflowNotificationRule rule : rules) {
            NotificationChannel ch;
            try {
                ch = NotificationChannel.fromString(rule.getChannel());
            } catch (IllegalArgumentException ex) {
                log.warn("[NOTIF-RULE-SKIP] Canal no soportado en regla id={}: {}", rule.getId(), rule.getChannel());
                continue;
            }

            String dedupKey = buildDedupKey(event, ch, rule.getId());
            if (outboxRepository.findByDedupKey(dedupKey).isPresent()) {
                continue;
            }

            String subjectTpl = event.getDefaultSubject() != null
                    ? event.getDefaultSubject()
                    : "[" + event.getApplicationCode() + "] " + event.getEventType().name();
            String bodyTpl = event.getDefaultBody() != null
                    ? event.getDefaultBody()
                    : "Evento " + event.getEventType().name() + " en " + event.getApplicationCode();

            if (rule.getTemplateCode() != null && !rule.getTemplateCode().isBlank()) {
                Optional<WorkflowNotificationTemplate> tplOpt = templateRepository
                        .findFirstByTemplateCodeAndApplicationCodeAndChannelAndActiveTrue(
                                rule.getTemplateCode(), event.getApplicationCode(), ch.name())
                        .or(() -> templateRepository.findFirstByTemplateCodeAndApplicationCodeIsNullAndChannelAndActiveTrue(
                                rule.getTemplateCode(), ch.name()));
                if (tplOpt.isPresent()) {
                    subjectTpl = tplOpt.get().getSubjectTemplate();
                    bodyTpl = tplOpt.get().getBodyTemplate();
                }
            }

            boolean escapeHtml = (ch == NotificationChannel.EMAIL);
            String renderedSubject = templateRenderer.render(subjectTpl, ctx, false);
            String renderedBody = templateRenderer.render(bodyTpl, ctx, escapeHtml);

            WorkflowNotificationOutbox saved = outboxRepository.save(WorkflowNotificationOutbox.builder()
                    .dedupKey(dedupKey)
                    .applicationCode(event.getApplicationCode())
                    .processInstanceId(event.getProcessInstanceId())
                    .taskId(event.getTaskId())
                    .eventType(event.getEventType().name())
                    .channel(ch.name())
                    .recipientUser(event.getRecipientUser())
                    .recipientRole(event.getRecipientRole())
                    .recipientEmail(event.getRecipientEmail())
                    .costCenterCode(event.getCostCenterCode())
                    .subject(renderedSubject)
                    .body(renderedBody)
                    .actionUrl(actionUrl)
                    .status("PENDING")
                    .retryCount(0)
                    .maxRetries(3)
                    .nextRetryAt(now)
                    .createdAt(now)
                    .build());

            createdIds.add(saved.getId());
            eventPublisher.publishEvent(new OutboxReadyEvent(saved.getId()));
        }
        return createdIds;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onOutboxReady(OutboxReadyEvent readyEvent) {
        dispatchOutboxById(readyEvent.outboxId());
    }

    @Scheduled(fixedDelayString = "${app.workflow.notifications.outbox-sweep-ms:30000}")
    @Transactional
    public int processPendingOutbox() {
        LocalDateTime now = LocalDateTime.now();
        List<WorkflowNotificationOutbox> due = outboxRepository
                .findByStatusInAndNextRetryAtLessThanEqualOrderByCreatedAtAsc(List.of("PENDING", "RETRY"), now);
        int processed = 0;
        for (WorkflowNotificationOutbox item : due) {
            if (dispatchOutboxItem(item)) {
                processed++;
            }
        }
        return processed;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean dispatchOutboxById(Long outboxId) {
        return outboxRepository.findById(outboxId)
                .map(this::dispatchOutboxItem)
                .orElse(false);
    }

    /**
     * Barrido programado de recordatorios SLA (TASK_DUE_SOON y TASK_OVERDUE) sobre tareas activas con dueDate.
     */
    @Scheduled(fixedDelayString = "${app.workflow.notifications.sla-sweep-ms:300000}")
    @Transactional
    public int processSlaReminders() {
        List<WorkflowNotificationRule> dueSoonRules = ruleRepository
                .findByEventTypeAndEnabledTrue(WorkflowNotificationEventType.TASK_DUE_SOON.name());
        List<WorkflowNotificationRule> overdueRules = ruleRepository
                .findByEventTypeAndEnabledTrue(WorkflowNotificationEventType.TASK_OVERDUE.name());
        if (dueSoonRules.isEmpty() && overdueRules.isEmpty()) {
            return 0;
        }

        List<Task> tasksWithDueDate = taskService.createTaskQuery().active().list();
        LocalDateTime now = LocalDateTime.now();
        int enqueued = 0;

        for (Task task : tasksWithDueDate) {
            if (task.getDueDate() == null) continue;
            LocalDateTime dueAt = LocalDateTime.ofInstant(task.getDueDate().toInstant(), ZoneId.systemDefault());
            var linkOpt = instanceLinkRepository.findByProcessInstanceId(task.getProcessInstanceId());
            if (linkOpt.isEmpty()) continue;
            var link = linkOpt.get();

            if (!dueAt.isAfter(now)) {
                enqueued += enqueueEvent(WorkflowNotificationDomainEvent.builder()
                        .eventId("SLA-OVERDUE:" + task.getId() + ":" + dueAt.toLocalDate())
                        .eventType(WorkflowNotificationEventType.TASK_OVERDUE)
                        .applicationCode(link.getApplicationCode())
                        .processDefinitionKey(link.getProcessDefinitionKey())
                        .processInstanceId(link.getProcessInstanceId())
                        .taskId(task.getId())
                        .taskDefinitionKey(task.getTaskDefinitionKey())
                        .taskName(task.getName())
                        .businessKey(link.getBusinessKey())
                        .costCenterCode(link.getCostCenterCode())
                        .recipientUser(task.getAssignee())
                        .defaultSubject("Tarea vencida: " + task.getName())
                        .defaultBody("La tarea " + task.getName() + " (folio " + link.getBusinessKey() + ") ha vencido.")
                        .build()).size();
            } else {
                int windowHours = dueSoonRules.stream()
                        .filter(r -> r.getApplicationCode().equalsIgnoreCase(link.getApplicationCode()))
                        .map(WorkflowNotificationRule::getDueSoonHours)
                        .filter(Objects::nonNull)
                        .findFirst()
                        .orElse(24);
                if (!dueAt.isAfter(now.plusHours(windowHours))) {
                    enqueued += enqueueEvent(WorkflowNotificationDomainEvent.builder()
                            .eventId("SLA-DUESOON:" + task.getId() + ":" + dueAt.toLocalDate())
                            .eventType(WorkflowNotificationEventType.TASK_DUE_SOON)
                            .applicationCode(link.getApplicationCode())
                            .processDefinitionKey(link.getProcessDefinitionKey())
                            .processInstanceId(link.getProcessInstanceId())
                            .taskId(task.getId())
                            .taskDefinitionKey(task.getTaskDefinitionKey())
                            .taskName(task.getName())
                            .businessKey(link.getBusinessKey())
                            .costCenterCode(link.getCostCenterCode())
                            .recipientUser(task.getAssignee())
                            .defaultSubject("Recordatorio: tarea próxima a vencer - " + task.getName())
                            .defaultBody("La tarea " + task.getName() + " (folio " + link.getBusinessKey() + ") vence pronto.")
                            .build()).size();
                }
            }
        }
        return enqueued;
    }

    private boolean dispatchOutboxItem(WorkflowNotificationOutbox item) {
        if ("SENT".equals(item.getStatus()) || "FAILED".equals(item.getStatus())) {
            return false;
        }
        NotificationChannel ch = NotificationChannel.fromString(item.getChannel());
        NotificationChannelDispatcher dispatcher = dispatchers.get(ch);
        int attempt = item.getRetryCount() + 1;
        LocalDateTime now = LocalDateTime.now();

        if (dispatcher == null) {
            item.setStatus("FAILED");
            item.setLastError("No existe adaptador registrado para canal " + ch);
            item.setProcessedAt(now);
            outboxRepository.save(item);
            return false;
        }

        try {
            String response = dispatcher.dispatch(item);
            item.setStatus("SENT");
            item.setRetryCount(attempt);
            item.setProcessedAt(now);
            item.setLastError(null);
            outboxRepository.save(item);

            deliveryLogRepository.save(WorkflowNotificationDeliveryLog.builder()
                    .outboxId(item.getId())
                    .applicationCode(item.getApplicationCode())
                    .channel(item.getChannel())
                    .recipient(resolveRecipientLabel(item))
                    .attemptNumber(attempt)
                    .status("SENT")
                    .providerResponse(response)
                    .createdAt(now)
                    .build());
            return true;
        } catch (Exception ex) {
            item.setRetryCount(attempt);
            item.setLastError(ex.getMessage() != null ? ex.getMessage().substring(0, Math.min(990, ex.getMessage().length())) : ex.getClass().getSimpleName());
            if (attempt >= item.getMaxRetries()) {
                item.setStatus("FAILED");
                item.setProcessedAt(now);
            } else {
                item.setStatus("RETRY");
                item.setNextRetryAt(now.plusSeconds(30L * attempt));
            }
            outboxRepository.save(item);

            deliveryLogRepository.save(WorkflowNotificationDeliveryLog.builder()
                    .outboxId(item.getId())
                    .applicationCode(item.getApplicationCode())
                    .channel(item.getChannel())
                    .recipient(resolveRecipientLabel(item))
                    .attemptNumber(attempt)
                    .status("FAILED")
                    .errorMessage(item.getLastError())
                    .createdAt(now)
                    .build());
            return false;
        }
    }

    private boolean matchesRule(WorkflowNotificationRule rule, WorkflowNotificationDomainEvent event) {
        boolean procOk = rule.getProcessDefinitionKey() == null || rule.getProcessDefinitionKey().isBlank()
                || rule.getProcessDefinitionKey().equalsIgnoreCase(event.getProcessDefinitionKey());
        boolean taskOk = rule.getTaskDefinitionKey() == null || rule.getTaskDefinitionKey().isBlank()
                || rule.getTaskDefinitionKey().equalsIgnoreCase(event.getTaskDefinitionKey());
        return procOk && taskOk;
    }

    private String buildDedupKey(WorkflowNotificationDomainEvent event, NotificationChannel ch, Long ruleId) {
        String base = event.getEventId() != null && !event.getEventId().isBlank()
                ? event.getEventId()
                : (event.getProcessInstanceId() + ":" + event.getTaskId() + ":" + event.getEventType().name());
        String key = base + ":" + ch.name() + ":R" + ruleId;
        return key.length() > 220 ? key.substring(0, 220) : key;
    }

    private Map<String, Object> buildTemplateContext(WorkflowNotificationDomainEvent event) {
        Map<String, Object> ctx = new HashMap<>();
        if (event.getVariables() != null) {
            ctx.putAll(event.getVariables());
        }
        ctx.put("applicationCode", event.getApplicationCode());
        ctx.put("processDefinitionKey", event.getProcessDefinitionKey());
        ctx.put("processInstanceId", event.getProcessInstanceId());
        ctx.put("taskId", event.getTaskId());
        ctx.put("taskDefinitionKey", event.getTaskDefinitionKey());
        ctx.put("taskName", event.getTaskName());
        ctx.put("businessKey", event.getBusinessKey());
        ctx.put("costCenterCode", event.getCostCenterCode());
        ctx.put("actorUsername", event.getActorUsername());
        ctx.put("recipientUser", event.getRecipientUser());
        ctx.put("outcome", event.getOutcome());
        ctx.put("eventType", event.getEventType().name());
        return ctx;
    }

    private String resolveRecipientLabel(WorkflowNotificationOutbox item) {
        if (item.getRecipientEmail() != null && !item.getRecipientEmail().isBlank()) return item.getRecipientEmail();
        if (item.getRecipientUser() != null && !item.getRecipientUser().isBlank()) return item.getRecipientUser();
        return item.getRecipientRole();
    }
}
