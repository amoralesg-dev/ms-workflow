package com.rassini.workflow.service.impl;

import com.rassini.workflow.dto.CancelSubstitutionRequest;
import com.rassini.workflow.dto.CreateSubstitutionRequest;
import com.rassini.workflow.dto.WorkflowApproverSubstitutionDTO;
import com.rassini.workflow.dto.WorkflowTaskDelegationDTO;
import com.rassini.workflow.entity.WorkflowApproverSubstitution;
import com.rassini.workflow.entity.WorkflowInstanceLink;
import com.rassini.workflow.entity.WorkflowNotification;
import com.rassini.workflow.entity.WorkflowTaskActionLog;
import com.rassini.workflow.entity.WorkflowTaskDelegation;
import com.rassini.workflow.exception.BusinessException;
import com.rassini.workflow.exception.ResourceNotFoundException;
import com.rassini.workflow.repository.WorkflowApproverSubstitutionRepository;
import com.rassini.workflow.repository.WorkflowInstanceLinkRepository;
import com.rassini.workflow.repository.WorkflowNotificationRepository;
import com.rassini.workflow.repository.WorkflowTaskActionLogRepository;
import com.rassini.workflow.repository.WorkflowTaskDelegationRepository;
import com.rassini.workflow.security.DelegateIdentityValidationService;
import com.rassini.workflow.service.WorkflowSubstitutionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.flowable.engine.RuntimeService;
import org.flowable.engine.TaskService;
import org.flowable.task.api.Task;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class WorkflowSubstitutionServiceImpl implements WorkflowSubstitutionService {

    private final WorkflowApproverSubstitutionRepository substitutionRepository;
    private final WorkflowTaskDelegationRepository delegationRepository;
    private final WorkflowInstanceLinkRepository instanceLinkRepository;
    private final WorkflowTaskActionLogRepository actionLogRepository;
    private final WorkflowNotificationRepository notificationRepository;
    private final TaskService taskService;
    private final RuntimeService runtimeService;
    private final NominalApproverResolver nominalApproverResolver;
    private final DelegateIdentityValidationService delegateIdentityValidationService;

    @Override
    @Transactional
    public WorkflowApproverSubstitutionDTO createSubstitution(CreateSubstitutionRequest request, String titularUsername) {
        if (titularUsername == null || titularUsername.isBlank() || "anonymousUser".equalsIgnoreCase(titularUsername)) {
            throw new AccessDeniedException("Usuario titular no autenticado");
        }
        String titular = titularUsername.trim();
        String substitute = request.getSubstituteUsername().trim();
        if (titular.equalsIgnoreCase(substitute)) {
            throw new BusinessException("No es posible programar una suplencia hacia el propio titular");
        }
        LocalDateTime now = LocalDateTime.now();
        if (!request.getEndsAt().isAfter(request.getStartsAt())) {
            throw new BusinessException("La fecha de fin debe ser posterior a la fecha de inicio");
        }
        if (!request.getEndsAt().isAfter(now)) {
            throw new BusinessException("La fecha de fin de la suplencia debe ser futura");
        }

        // Prevención de ciclos (directos o transitivos)
        assertNoCycle(titular, substitute);

        String appCode = normalizeOptional(request.getApplicationCode());
        String procKey = normalizeOptional(request.getProcessDefinitionKey());
        if (appCode == null) {
            throw new BusinessException("Debe especificar el alcance (applicationCode) para la suplencia programada; no se permiten delegaciones globales sin restricciones");
        }

        // Validar en IAM que titular y sustituto existen y están habilitados
        delegateIdentityValidationService.assertActiveIamUser(titular);
        delegateIdentityValidationService.assertActiveIamUser(substitute);

        // Prevención de traslapes en el mismo ámbito
        List<WorkflowApproverSubstitution> existing = substitutionRepository
                .findByTitularUsernameAndStatusIn(titular, List.of("SCHEDULED", "ACTIVE"));
        for (WorkflowApproverSubstitution s : existing) {
            refreshStatus(s, now);
            if (("SCHEDULED".equals(s.getStatus()) || "ACTIVE".equals(s.getStatus()))
                    && scopesOverlap(s.getApplicationCode(), appCode)
                    && scopesOverlap(s.getProcessDefinitionKey(), procKey)
                    && windowsOverlap(s.getStartsAt(), s.getEndsAt(), request.getStartsAt(), request.getEndsAt())) {
                throw new BusinessException("Ya existe una suplencia programada o activa que se traslapa en el periodo y ámbito indicados");
            }
        }

        String initialStatus = !request.getStartsAt().isAfter(now) ? "ACTIVE" : "SCHEDULED";
        WorkflowApproverSubstitution saved = substitutionRepository.save(WorkflowApproverSubstitution.builder()
                .titularUsername(titular)
                .substituteUsername(substitute)
                .applicationCode(appCode)
                .processDefinitionKey(procKey)
                .reason(request.getReason().trim())
                .includePendingTasks(request.isIncludePendingTasks())
                .status(initialStatus)
                .startsAt(request.getStartsAt())
                .endsAt(request.getEndsAt())
                .createdAt(now)
                .updatedAt(now)
                .build());

        if ("ACTIVE".equals(initialStatus) && saved.isIncludePendingTasks()) {
            applySubstitutionToExistingPendingTasks(saved);
        }

        return toDTO(saved);
    }

    @Override
    @Transactional
    public List<WorkflowApproverSubstitutionDTO> getMySubstitutions(String titularUsername) {
        LocalDateTime now = LocalDateTime.now();
        List<WorkflowApproverSubstitution> list = substitutionRepository.findByTitularUsernameOrderByCreatedAtDesc(titularUsername);
        for (WorkflowApproverSubstitution s : list) {
            refreshStatus(s, now);
        }
        return list.stream().map(this::toDTO).toList();
    }

    @Override
    @Transactional
    public WorkflowApproverSubstitutionDTO getMyActiveSubstitution(String titularUsername, String applicationCode, String processDefinitionKey) {
        return findActiveSubstitution(titularUsername, applicationCode, processDefinitionKey)
                .map(this::toDTO)
                .orElse(null);
    }

    @Override
    @Transactional
    public WorkflowApproverSubstitutionDTO cancelSubstitution(Long id, CancelSubstitutionRequest request, String requesterUsername) {
        WorkflowApproverSubstitution sub = substitutionRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Suplencia no encontrada: " + id));
        if (!sub.getTitularUsername().equalsIgnoreCase(requesterUsername)) {
            throw new AccessDeniedException("Solo el titular puede cancelar sus propias suplencias");
        }
        LocalDateTime now = LocalDateTime.now();
        refreshStatus(sub, now);
        if ("EXPIRED".equals(sub.getStatus()) || "CANCELLED".equals(sub.getStatus())) {
            throw new BusinessException("La suplencia ya se encuentra en estado " + sub.getStatus());
        }
        sub.setStatus("CANCELLED");
        sub.setCancelledBy(requesterUsername);
        sub.setCancelledAt(now);
        sub.setCancellationReason(request.getReason().trim());
        sub.setUpdatedAt(now);
        substitutionRepository.save(sub);
        revertDelegationsForSubstitution(sub, "REVOKED", requesterUsername,
                "Cancelación de suplencia #" + sub.getId() + ": " + request.getReason().trim(), now);
        return toDTO(sub);
    }

    @Override
    @Transactional(readOnly = true)
    public List<WorkflowTaskDelegationDTO> getTasksReceivedBySubstitution(String substituteUsername) {
        List<Task> assigned = taskService.createTaskQuery().taskAssignee(substituteUsername).list();
        List<WorkflowTaskDelegationDTO> result = new ArrayList<>();
        for (Task t : assigned) {
            delegationRepository.findFirstByTaskIdAndStatusOrderByCreatedAtDesc(t.getId(), "ACTIVE")
                    .filter(d -> substituteUsername.equalsIgnoreCase(d.getDelegatedTo()))
                    .ifPresent(d -> result.add(WorkflowTaskDelegationDTO.builder()
                            .id(d.getId())
                            .taskId(d.getTaskId())
                            .processInstanceId(d.getProcessInstanceId())
                            .processDefinitionKey(d.getProcessDefinitionKey())
                            .applicationCode(d.getApplicationCode())
                            .delegationType(d.getDelegationType())
                            .originalOwner(d.getOriginalOwner())
                            .delegatedTo(d.getDelegatedTo())
                            .authorizedBy(d.getAuthorizedBy())
                            .reason(d.getReason())
                            .status(d.getStatus())
                            .startsAt(d.getStartsAt())
                            .expiresAt(d.getExpiresAt())
                            .createdAt(d.getCreatedAt())
                            .build()));
        }
        return result;
    }

    @Override
    @Transactional
    public void applyActiveSubstitutionsToTasks(WorkflowInstanceLink link, List<Task> tasks) {
        if (link == null || tasks == null || tasks.isEmpty()) {
            return;
        }
        Map<String, Object> vars = runtimeService.getVariables(link.getProcessInstanceId());

        for (Task task : tasks) {
            // Resolver titular nominal mediante NominalApproverResolver sin redirigir tareas solo de candidateGroups
            Optional<String> optTitular = nominalApproverResolver.resolveNominalApprover(link, task, vars);
            if (optTitular.isEmpty()) {
                continue;
            }
            String titular = optTitular.get();

            Optional<WorkflowApproverSubstitution> optSub = findActiveSubstitution(
                    titular, link.getApplicationCode(), link.getProcessDefinitionKey());
            if (optSub.isEmpty()) {
                continue;
            }

            WorkflowApproverSubstitution sub = optSub.get();
            if (sub.getSubstituteUsername().equalsIgnoreCase(link.getRequestedBy())) {
                log.warn("Suplencia {} omitida en tarea {} por segregación de funciones (sustituto == solicitante).",
                        sub.getId(), task.getId());
                continue;
            }

            applySingleSubstitution(link, task, titular, sub);
        }
    }

    private void applySubstitutionToExistingPendingTasks(WorkflowApproverSubstitution sub) {
        List<Task> pending = taskService.createTaskQuery().taskAssignee(sub.getTitularUsername()).list();
        for (Task task : pending) {
            instanceLinkRepository.findByProcessInstanceId(task.getProcessInstanceId()).ifPresent(link -> {
                if (matchesScope(sub, link.getApplicationCode(), link.getProcessDefinitionKey())
                        && !sub.getSubstituteUsername().equalsIgnoreCase(link.getRequestedBy())) {
                    applySingleSubstitution(link, task, sub.getTitularUsername(), sub);
                }
            });
        }
    }

    private void applySingleSubstitution(WorkflowInstanceLink link, Task task, String titular, WorkflowApproverSubstitution sub) {
        LocalDateTime now = LocalDateTime.now();
        taskService.setOwner(task.getId(), titular);
        taskService.delegateTask(task.getId(), sub.getSubstituteUsername());

        WorkflowTaskDelegation saved = delegationRepository.save(WorkflowTaskDelegation.builder()
                .taskId(task.getId())
                .processInstanceId(link.getProcessInstanceId())
                .processDefinitionKey(link.getProcessDefinitionKey())
                .applicationCode(link.getApplicationCode())
                .delegationType("DELEGATION")
                .originalOwner(titular)
                .delegatedTo(sub.getSubstituteUsername())
                .authorizedBy(sub.getTitularUsername())
                .reason("Suplencia programada #" + sub.getId() + ": " + sub.getReason())
                .status("ACTIVE")
                .startsAt(now)
                .expiresAt(sub.getEndsAt())
                .substitutionId(sub.getId())
                .createdAt(now)
                .build());

        actionLogRepository.save(WorkflowTaskActionLog.builder()
                .processInstanceId(link.getProcessInstanceId())
                .taskId(task.getId())
                .taskDefinitionKey(task.getTaskDefinitionKey())
                .taskName(task.getName())
                .actionType("AUTO_SUBSTITUTION")
                .performedBy(sub.getTitularUsername())
                .comment("Asignada automáticamente por suplencia programada a " + sub.getSubstituteUsername())
                .idempotencyKey(task.getId() + ":AUTO_SUB:" + saved.getId())
                .createdAt(now)
                .build());

        String dedupKey = link.getProcessInstanceId() + ":" + task.getId() + ":TASK_SUBSTITUTED:" + saved.getId();
        try {
            notificationRepository.save(WorkflowNotification.builder()
                    .applicationCode(link.getApplicationCode())
                    .processInstanceId(link.getProcessInstanceId())
                    .taskId(task.getId())
                    .recipientUser(sub.getSubstituteUsername())
                    .costCenterCode(link.getCostCenterCode())
                    .eventType("TASK_DELEGATED")
                    .dedupKey(dedupKey)
                    .title("Tarea asignada por suplencia: " + task.getName())
                    .message("Recibida por suplencia programada de " + titular + " (folio " + link.getBusinessKey() + ").")
                    .readFlag(false)
                    .createdAt(now)
                    .build());
        } catch (Exception ignored) {
            log.debug("Notificación duplicada omitida para dedupKey={}", dedupKey);
        }
    }

    private Optional<WorkflowApproverSubstitution> findActiveSubstitution(String titular, String appCode, String procKey) {
        LocalDateTime now = LocalDateTime.now();
        List<WorkflowApproverSubstitution> candidates = substitutionRepository
                .findByTitularUsernameAndStatusIn(titular, List.of("SCHEDULED", "ACTIVE"));
        for (WorkflowApproverSubstitution s : candidates) {
            refreshStatus(s, now);
            if ("ACTIVE".equals(s.getStatus()) && matchesScope(s, appCode, procKey)) {
                return Optional.of(s);
            }
        }
        return Optional.empty();
    }

    @Override
    @Transactional
    @org.springframework.scheduling.annotation.Scheduled(fixedDelayString = "${app.workflow.substitution.expiration-sweep-ms:60000}")
    public int processExpiredSubstitutionsAndDelegations() {
        LocalDateTime now = LocalDateTime.now();
        int reverted = 0;

        List<WorkflowApproverSubstitution> expiredSubs =
                substitutionRepository.findByStatusInAndEndsAtLessThanEqual(List.of("SCHEDULED", "ACTIVE"), now);
        for (WorkflowApproverSubstitution s : expiredSubs) {
            reverted += refreshStatus(s, now);
        }

        List<WorkflowTaskDelegation> expiredDelegations =
                delegationRepository.findByStatusAndExpiresAtLessThanEqual("ACTIVE", now);
        for (WorkflowTaskDelegation del : expiredDelegations) {
            if (revertSingleDelegation(del, "EXPIRED", "SYSTEM_SCHEDULER",
                    "Vencimiento automático de delegación #" + del.getId(), now)) {
                reverted++;
            }
        }
        return reverted;
    }

    private int refreshStatus(WorkflowApproverSubstitution s, LocalDateTime now) {
        if ("CANCELLED".equals(s.getStatus()) || "EXPIRED".equals(s.getStatus())) {
            return 0;
        }
        if (!now.isBefore(s.getEndsAt())) {
            s.setStatus("EXPIRED");
            s.setUpdatedAt(now);
            substitutionRepository.save(s);
            return revertDelegationsForSubstitution(s, "EXPIRED", "SYSTEM_SCHEDULER",
                    "Vencimiento automático de suplencia programada #" + s.getId(), now);
        } else if ("SCHEDULED".equals(s.getStatus()) && !now.isBefore(s.getStartsAt())) {
            s.setStatus("ACTIVE");
            s.setUpdatedAt(now);
            substitutionRepository.save(s);
        }
        return 0;
    }

    private int revertDelegationsForSubstitution(WorkflowApproverSubstitution sub,
                                                 String targetStatus,
                                                 String actor,
                                                 String reason,
                                                 LocalDateTime now) {
        List<WorkflowTaskDelegation> activeLinked =
                delegationRepository.findBySubstitutionIdAndStatus(sub.getId(), "ACTIVE");
        int count = 0;
        for (WorkflowTaskDelegation del : activeLinked) {
            if (revertSingleDelegation(del, targetStatus, actor, reason, now)) {
                count++;
            }
        }
        return count;
    }

    private boolean revertSingleDelegation(WorkflowTaskDelegation del,
                                           String targetStatus,
                                           String actor,
                                           String reason,
                                           LocalDateTime now) {
        if (!"ACTIVE".equals(del.getStatus())) {
            return false;
        }
        Task task = taskService.createTaskQuery().taskId(del.getTaskId()).active().singleResult();
        del.setStatus(targetStatus);
        del.setRevokedBy(actor);
        del.setRevokedAt(now);
        del.setRevocationReason(reason);
        delegationRepository.save(del);

        if (task == null) {
            // Tarea ya completada o cancelada: no modificar en Flowable
            return false;
        }
        if (del.getDelegatedTo() == null || !del.getDelegatedTo().equalsIgnoreCase(task.getAssignee())) {
            // Tarea reasignada posteriormente por otro mecanismo: no sobrescribir
            return false;
        }

        if (del.getOriginalOwner() != null && !del.getOriginalOwner().isBlank()) {
            taskService.setAssignee(task.getId(), del.getOriginalOwner());
        } else {
            taskService.setAssignee(task.getId(), null);
        }
        taskService.setOwner(task.getId(), null);

        String idempotencyKey = task.getId() + ":DELEGATION_REVERT:" + del.getId() + ":" + targetStatus;
        if (actionLogRepository.findByIdempotencyKey(idempotencyKey).isEmpty()) {
            actionLogRepository.save(WorkflowTaskActionLog.builder()
                    .processInstanceId(del.getProcessInstanceId())
                    .taskId(task.getId())
                    .taskDefinitionKey(task.getTaskDefinitionKey())
                    .taskName(task.getName())
                    .actionType("EXPIRED".equals(targetStatus) ? "DELEGATION_EXPIRED" : "DELEGATION_REVOKED")
                    .performedBy(actor)
                    .comment("Tarea devuelta al titular " + del.getOriginalOwner()
                            + " desde sustituto " + del.getDelegatedTo() + ". " + reason)
                    .idempotencyKey(idempotencyKey)
                    .createdAt(now)
                    .build());
        }
        return true;
    }

    private void assertNoCycle(String titular, String substitute) {
        Set<String> visited = new HashSet<>();
        Deque<String> queue = new ArrayDeque<>();
        queue.add(substitute.toLowerCase());
        while (!queue.isEmpty()) {
            String current = queue.poll();
            if (!visited.add(current)) {
                continue;
            }
            List<WorkflowApproverSubstitution> nextSubs = substitutionRepository
                    .findByTitularUsernameAndStatusIn(current, List.of("SCHEDULED", "ACTIVE"));
            for (WorkflowApproverSubstitution s : nextSubs) {
                if (s.getSubstituteUsername().equalsIgnoreCase(titular)) {
                    throw new BusinessException("Suplencia cíclica o cruzada detectada entre " + titular + " y " + substitute);
                }
                queue.add(s.getSubstituteUsername().toLowerCase());
            }
        }
    }

    private boolean matchesScope(WorkflowApproverSubstitution s, String appCode, String procKey) {
        boolean appOk = s.getApplicationCode() == null || s.getApplicationCode().equalsIgnoreCase(appCode);
        boolean procOk = s.getProcessDefinitionKey() == null || s.getProcessDefinitionKey().equalsIgnoreCase(procKey);
        return appOk && procOk;
    }

    private boolean scopesOverlap(String a, String b) {
        return a == null || b == null || a.equalsIgnoreCase(b);
    }

    private boolean windowsOverlap(LocalDateTime s1, LocalDateTime e1, LocalDateTime s2, LocalDateTime e2) {
        return s1.isBefore(e2) && s2.isBefore(e1);
    }

    private String normalizeOptional(String raw) {
        return (raw == null || raw.isBlank()) ? null : raw.trim().toUpperCase();
    }

    private WorkflowApproverSubstitutionDTO toDTO(WorkflowApproverSubstitution s) {
        return WorkflowApproverSubstitutionDTO.builder()
                .id(s.getId())
                .titularUsername(s.getTitularUsername())
                .substituteUsername(s.getSubstituteUsername())
                .applicationCode(s.getApplicationCode())
                .processDefinitionKey(s.getProcessDefinitionKey())
                .reason(s.getReason())
                .includePendingTasks(s.isIncludePendingTasks())
                .status(s.getStatus())
                .startsAt(s.getStartsAt())
                .endsAt(s.getEndsAt())
                .cancelledBy(s.getCancelledBy())
                .cancelledAt(s.getCancelledAt())
                .cancellationReason(s.getCancellationReason())
                .createdAt(s.getCreatedAt())
                .build();
    }
}
