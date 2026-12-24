package com.rassini.workflow.service.impl;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rassini.workflow.dto.CompleteWorkflowTaskRequest;
import com.rassini.workflow.dto.DelegateWorkflowTaskRequest;
import com.rassini.workflow.dto.ReassignWorkflowTaskRequest;
import com.rassini.workflow.dto.RevokeDelegationRequest;
import com.rassini.workflow.dto.WorkflowTaskDelegationDTO;
import com.rassini.workflow.entity.WorkflowTaskDelegation;
import com.rassini.workflow.repository.WorkflowTaskDelegationRepository;
import com.rassini.workflow.security.DelegateIdentityValidationService;
import org.flowable.task.api.DelegationState;
import com.rassini.workflow.dto.StartWorkflowInstanceRequest;
import com.rassini.workflow.dto.WorkflowDefinitionDTO;
import com.rassini.workflow.dto.WorkflowHistoryItemDTO;
import com.rassini.workflow.dto.WorkflowInstanceDTO;
import com.rassini.workflow.dto.WorkflowNotificationDTO;
import com.rassini.workflow.dto.WorkflowTaskDTO;
import com.rassini.workflow.dto.WorkflowTaskSummaryDTO;
import com.rassini.workflow.entity.WorkflowAppRegistry;
import com.rassini.workflow.entity.WorkflowInstanceLink;
import com.rassini.workflow.entity.WorkflowNotification;
import com.rassini.workflow.entity.WorkflowNotificationRead;
import com.rassini.workflow.entity.WorkflowTaskActionLog;
import com.rassini.workflow.exception.BusinessException;
import com.rassini.workflow.exception.DuplicateActionException;
import com.rassini.workflow.exception.ResourceNotFoundException;
import com.rassini.workflow.repository.WorkflowAppRegistryRepository;
import com.rassini.workflow.repository.WorkflowInstanceLinkRepository;
import com.rassini.workflow.repository.WorkflowNotificationRepository;
import com.rassini.workflow.repository.WorkflowNotificationReadRepository;
import com.rassini.workflow.repository.WorkflowTaskActionLogRepository;
import com.rassini.workflow.security.WorkflowResourceAuthorizationService;
import com.rassini.workflow.service.WorkflowEngineService;
import com.rassini.workflow.service.WorkflowSubstitutionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.flowable.bpmn.model.BpmnModel;
import org.flowable.bpmn.model.Event;
import org.flowable.bpmn.model.FlowElement;
import org.flowable.bpmn.model.FlowNode;
import org.flowable.bpmn.model.Gateway;
import org.flowable.bpmn.model.GraphicInfo;
import org.flowable.bpmn.model.Process;
import org.flowable.bpmn.model.SequenceFlow;
import org.flowable.engine.HistoryService;
import org.flowable.engine.RepositoryService;
import org.flowable.engine.RuntimeService;
import org.flowable.engine.TaskService;
import org.flowable.engine.history.HistoricActivityInstance;
import org.flowable.engine.history.HistoricProcessInstance;
import org.flowable.engine.repository.Deployment;
import org.flowable.engine.repository.ProcessDefinition;
import org.flowable.engine.runtime.ProcessInstance;
import org.flowable.identitylink.api.IdentityLink;
import org.flowable.image.impl.DefaultProcessDiagramGenerator;
import org.flowable.task.api.Task;
import org.flowable.variable.api.history.HistoricVariableInstance;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class WorkflowEngineServiceImpl implements WorkflowEngineService {

    private final RepositoryService repositoryService;
    private final RuntimeService runtimeService;
    private final TaskService taskService;
    private final HistoryService historyService;
    private final WorkflowAppRegistryRepository appRegistryRepository;
    private final WorkflowInstanceLinkRepository instanceLinkRepository;
    private final WorkflowTaskActionLogRepository actionLogRepository;
    private final WorkflowNotificationRepository notificationRepository;
    private final WorkflowNotificationReadRepository notificationReadRepository;
    private final WorkflowTaskDelegationRepository delegationRepository;
    private final WorkflowResourceAuthorizationService authorizationService;
    private final DelegateIdentityValidationService delegateIdentityValidationService;
    private final WorkflowSubstitutionService substitutionService;
    private final LegacyEvaluacionProveedoresGatewayAdapter legacyEvaluacionAdapter;
    private final PlatformTransactionManager transactionManager;
    private final ObjectMapper objectMapper;

    @Override
    @Transactional(readOnly = true)
    public List<WorkflowDefinitionDTO> listDefinitions(String applicationCode) {
        return listDefinitions(applicationCode, false);
    }

    @Override
    @Transactional(readOnly = true)
    public List<WorkflowDefinitionDTO> listDefinitions(String applicationCode, boolean allVersions) {
        Set<String> allowedKeys = null;
        if (applicationCode != null && !applicationCode.isBlank()) {
            WorkflowAppRegistry app = validateApplication(applicationCode);
            authorizationService.assertCanAccessApplication(app);
            allowedKeys = parseAllowedKeys(app.getAllowedProcessKeys());
        } else {
            allowedKeys = authorizationService.resolveAuthorizedProcessKeysForCurrentUser();
        }

        var query = repositoryService.createProcessDefinitionQuery();
        if (!allVersions) {
            query.latestVersion();
        }
        List<ProcessDefinition> defs = query
                .orderByProcessDefinitionKey().asc()
                .orderByProcessDefinitionVersion().asc()
                .list();

        Map<String, Date> deploymentDates = repositoryService.createDeploymentQuery().list().stream()
                .collect(Collectors.toMap(Deployment::getId, Deployment::getDeploymentTime, (a, b) -> a));

        List<WorkflowDefinitionDTO> result = new ArrayList<>();
        for (ProcessDefinition d : defs) {
            if (allowedKeys != null && !allowedKeys.contains(d.getKey())) {
                continue;
            }
            result.add(WorkflowDefinitionDTO.builder()
                    .id(d.getId())
                    .processDefinitionKey(d.getKey())
                    .name(d.getName())
                    .version(d.getVersion())
                    .deploymentId(d.getDeploymentId())
                    .resourceName(d.getResourceName())
                    .suspended(d.isSuspended())
                    .deployedAt(toLocalDateTime(deploymentDates.get(d.getDeploymentId())))
                    .build());
        }
        return result;
    }

    @Override
    public WorkflowInstanceDTO startInstance(StartWorkflowInstanceRequest request, String requestedBy) {
        String appCode = request.getApplicationCode().trim().toUpperCase();
        String procKey = request.getProcessDefinitionKey().trim();
        String idempotencyKey = (request.getIdempotencyKey() != null && !request.getIdempotencyKey().isBlank())
                ? request.getIdempotencyKey().trim()
                : appCode + ":" + procKey + ":" + request.getBusinessEntityType().trim() + ":" + request.getBusinessEntityId().trim();

        TransactionTemplate txNew = new TransactionTemplate(transactionManager);
        txNew.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        try {
            return txNew.execute(status -> startInstanceInTransaction(request, requestedBy, appCode, procKey, idempotencyKey));
        } catch (DataIntegrityViolationException ex) {
            // Clasificación específica: recuperar en una transacción independiente (REQUIRES_NEW)
            // únicamente si la colisión corresponde a idempotency_key ya persistido por un hilo concurrente.
            WorkflowInstanceDTO existing = txNew.execute(status ->
                    instanceLinkRepository.findByIdempotencyKey(idempotencyKey)
                            .map(this::buildInstanceDTO)
                            .orElse(null));
            if (existing != null) {
                log.info("[MS-WORKFLOW][IDEMPOTENCY] Colisión concurrente resuelta idempotentemente para idempotencyKey={}", idempotencyKey);
                return existing;
            }
            throw ex;
        }
    }

    private WorkflowInstanceDTO startInstanceInTransaction(StartWorkflowInstanceRequest request,
                                                           String requestedBy,
                                                           String appCode,
                                                           String procKey,
                                                           String idempotencyKey) {
        WorkflowAppRegistry app = validateApplication(appCode);
        authorizationService.assertCanAccessApplication(app);
        Set<String> allowedKeys = parseAllowedKeys(app.getAllowedProcessKeys());
        if (!allowedKeys.contains(procKey)) {
            throw new AccessDeniedException("La aplicación " + appCode + " no está autorizada para iniciar el proceso " + procKey);
        }

        // Idempotencia: si ya existe una instancia con esa clave de idempotencia, retornarla sin duplicar
        Optional<WorkflowInstanceLink> existingByIdem = instanceLinkRepository.findByIdempotencyKey(idempotencyKey);
        if (existingByIdem.isPresent()) {
            log.info("[MS-WORKFLOW][IDEMPOTENCY] Retornando instancia existente para idempotencyKey={}", idempotencyKey);
            return buildInstanceDTO(existingByIdem.get());
        }

        // Verificar si ya hay una instancia activa para la misma entidad de negocio
        List<WorkflowInstanceLink> existingForEntity = instanceLinkRepository
                .findByApplicationCodeAndBusinessEntityTypeAndBusinessEntityIdOrderByCreatedAtDesc(
                        appCode, request.getBusinessEntityType().trim(), request.getBusinessEntityId().trim());
        for (WorkflowInstanceLink link : existingForEntity) {
            if ("ACTIVE".equalsIgnoreCase(link.getStatus()) && procKey.equals(link.getProcessDefinitionKey())) {
                log.info("[MS-WORKFLOW][CORRELATION] Retornando instancia activa existente processInstanceId={}", link.getProcessInstanceId());
                return buildInstanceDTO(link);
            }
        }

        ProcessDefinition definition = repositoryService.createProcessDefinitionQuery()
                .processDefinitionKey(procKey)
                .latestVersion()
                .singleResult();
        if (definition == null) {
            throw new ResourceNotFoundException("Definición BPMN no encontrada: " + procKey);
        }
        if (definition.isSuspended()) {
            throw new BusinessException("La definición de proceso " + procKey + " se encuentra suspendida");
        }

        Map<String, Object> vars = new HashMap<>();
        if (request.getVariables() != null) {
            vars.putAll(request.getVariables());
        }
        String technicalActor = (requestedBy != null && !requestedBy.isBlank()) ? requestedBy.trim() : "solicitante";
        String delegatedRequestedBy = (request.getRequestedBy() != null && !request.getRequestedBy().isBlank())
                ? request.getRequestedBy().trim() : null;
        boolean isTechnicalS2sCaller = "SYSTEM_SERVICE".equalsIgnoreCase(technicalActor);

        String effectiveUser;
        if (isTechnicalS2sCaller) {
            if (delegatedRequestedBy != null) {
                if ("SYSTEM_SERVICE".equalsIgnoreCase(delegatedRequestedBy)) {
                    throw new AccessDeniedException("SYSTEM_SERVICE no puede delegarse como solicitante humano.");
                }
                delegateIdentityValidationService.assertActiveIamUser(delegatedRequestedBy);
                effectiveUser = delegatedRequestedBy;
                vars.put("initiatedByService", technicalActor);
                log.info("[MS-WORKFLOW][S2S-DELEGATED] technicalActor={} delegatedRequestedBy={} businessKey={}",
                        technicalActor, effectiveUser, request.getBusinessKey().trim());
            } else if ("EVALUACION_PROVEEDORES".equalsIgnoreCase(procKey)) {
                throw new AccessDeniedException(
                        "El proceso EVALUACION_PROVEEDORES requiere una identidad humana válida (requestedBy) y no admite SYSTEM_SERVICE como solicitante.");
            } else {
                effectiveUser = technicalActor;
            }
        } else {
            if (delegatedRequestedBy != null && !delegatedRequestedBy.equalsIgnoreCase(technicalActor)) {
                throw new AccessDeniedException(
                        "No está autorizado para iniciar un proceso en nombre de otro usuario (" + delegatedRequestedBy + ").");
            }
            effectiveUser = technicalActor;
        }
        String costCenter = null;
        if (request.getCostCenterCode() != null && !request.getCostCenterCode().isBlank()) {
            costCenter = request.getCostCenterCode().trim();
        } else if (vars.get("costCenterCode") != null && !String.valueOf(vars.get("costCenterCode")).isBlank()) {
            costCenter = String.valueOf(vars.get("costCenterCode")).trim();
        }

        vars.put("applicationCode", appCode);
        vars.put("businessKey", request.getBusinessKey().trim());
        vars.put("businessEntityType", request.getBusinessEntityType().trim());
        vars.put("businessEntityId", request.getBusinessEntityId().trim());
        vars.put("requestedBy", effectiveUser);
        if (costCenter != null) {
            vars.put("costCenterCode", costCenter);
        }

        ProcessInstance pi = runtimeService.startProcessInstanceByKey(procKey, request.getBusinessKey().trim(), vars);

        List<Task> activeTasks = taskService.createTaskQuery()
                .processInstanceId(pi.getProcessInstanceId())
                .orderByTaskCreateTime().asc()
                .list();

        String currentActId = activeTasks.isEmpty() ? null : activeTasks.get(0).getTaskDefinitionKey();
        String currentActName = activeTasks.isEmpty() ? "Completado" : activeTasks.get(0).getName();
        boolean isEnded = pi.isEnded() || activeTasks.isEmpty();

        WorkflowInstanceLink link = WorkflowInstanceLink.builder()
                .applicationCode(appCode)
                .processDefinitionKey(procKey)
                .processDefinitionVersion(definition.getVersion())
                .businessKey(request.getBusinessKey().trim())
                .businessEntityType(request.getBusinessEntityType().trim())
                .businessEntityId(request.getBusinessEntityId().trim())
                .processInstanceId(pi.getProcessInstanceId())
                .idempotencyKey(idempotencyKey)
                .requestedBy(effectiveUser)
                .costCenterCode(costCenter)
                .status(isEnded ? "COMPLETED" : "ACTIVE")
                .currentActivityId(currentActId)
                .currentActivityName(currentActName)
                .variablesJson(toJson(vars))
                .versionLock(0L)
                .createdAt(LocalDateTime.now())
                .completedAt(isEnded ? LocalDateTime.now() : null)
                .build();

        WorkflowInstanceLink saved = instanceLinkRepository.saveAndFlush(link);
        createNotificationsForTasks(saved, activeTasks);

        return buildInstanceDTO(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public WorkflowInstanceDTO getInstance(String processInstanceId) {
        WorkflowInstanceLink link = instanceLinkRepository.findByProcessInstanceId(processInstanceId)
                .orElseThrow(() -> new ResourceNotFoundException("Instancia de workflow no encontrada: " + processInstanceId));
        authorizationService.assertCanReadInstance(link);
        return buildInstanceDTO(link);
    }

    @Override
    @Transactional(readOnly = true)
    public List<WorkflowInstanceDTO> listInstancesByEntity(String applicationCode, String businessEntityType, String businessEntityId) {
        WorkflowAppRegistry app = validateApplication(applicationCode);
        authorizationService.assertCanAccessApplication(app);
        List<WorkflowInstanceLink> links;
        if (businessEntityType != null && !businessEntityType.isBlank() && businessEntityId != null && !businessEntityId.isBlank()) {
            links = instanceLinkRepository.findByApplicationCodeAndBusinessEntityTypeAndBusinessEntityIdOrderByCreatedAtDesc(
                    applicationCode.trim().toUpperCase(), businessEntityType.trim(), businessEntityId.trim());
        } else {
            links = instanceLinkRepository.findByApplicationCodeOrderByCreatedAtDesc(applicationCode.trim().toUpperCase());
        }
        return links.stream().map(this::buildInstanceDTO).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<WorkflowHistoryItemDTO> getInstanceHistory(String processInstanceId) {
        WorkflowInstanceLink link = instanceLinkRepository.findByProcessInstanceId(processInstanceId)
                .orElseThrow(() -> new ResourceNotFoundException("Instancia de workflow no encontrada: " + processInstanceId));
        authorizationService.assertCanReadInstance(link);

        List<HistoricActivityInstance> activities = historyService.createHistoricActivityInstanceQuery()
                .processInstanceId(processInstanceId)
                .orderByHistoricActivityInstanceStartTime().asc()
                .list();

        Map<String, WorkflowTaskActionLog> logsByTaskId = actionLogRepository
                .findByProcessInstanceIdOrderByCreatedAtAsc(processInstanceId).stream()
                .collect(Collectors.toMap(WorkflowTaskActionLog::getTaskId, x -> x, (a, b) -> b));

        List<WorkflowHistoryItemDTO> items = new ArrayList<>();
        for (HistoricActivityInstance act : activities) {
            if ("sequenceFlow".equalsIgnoreCase(act.getActivityType())) {
                continue;
            }
            WorkflowTaskActionLog actionLog = act.getTaskId() != null ? logsByTaskId.get(act.getTaskId()) : null;
            items.add(WorkflowHistoryItemDTO.builder()
                    .activityId(act.getActivityId())
                    .activityName(act.getActivityName())
                    .activityType(act.getActivityType())
                    .taskId(act.getTaskId())
                    .assignee(act.getAssignee())
                    .actionType(actionLog != null ? actionLog.getActionType() : ("serviceTask".equals(act.getActivityType()) ? "AUTO_EXECUTED" : null))
                    .performedBy(actionLog != null ? actionLog.getPerformedBy() : act.getAssignee())
                    .performedRole(actionLog != null ? actionLog.getPerformedRole() : null)
                    .comment(actionLog != null ? actionLog.getComment() : null)
                    .startTime(toLocalDateTime(act.getStartTime()))
                    .endTime(toLocalDateTime(act.getEndTime()))
                    .durationInMillis(act.getDurationInMillis())
                    .build());
        }
        return items;
    }

    @Override
    @Transactional
    public List<WorkflowTaskDTO> getMyTasks(String username, Set<String> roles, String costCenterCode, String applicationCode) {
        return getMyTasks(username, roles, costCenterCode, applicationCode, null, null, "desc");
    }

    @Override
    @Transactional
    public List<WorkflowTaskDTO> getMyTasks(String username, Set<String> roles, String costCenterCode, String applicationCode,
                                            Integer page, Integer size, String sort) {
        substitutionService.processExpiredSubstitutionsAndDelegations();
        var query = taskService.createTaskQuery().active().orderByTaskCreateTime();
        List<Task> allActiveTasks = "asc".equalsIgnoreCase(sort) ? query.asc().list() : query.desc().list();

        Set<String> normalizedRoles = normalizeAuthorities(roles, costCenterCode);

        List<WorkflowTaskDTO> result = new ArrayList<>();
        for (Task task : allActiveTasks) {
            Optional<WorkflowInstanceLink> linkOpt = instanceLinkRepository.findByProcessInstanceId(task.getProcessInstanceId());
            if (linkOpt.isEmpty()) {
                continue;
            }
            WorkflowInstanceLink link = linkOpt.get();
            if (applicationCode != null && !applicationCode.isBlank()
                    && !applicationCode.trim().equalsIgnoreCase(link.getApplicationCode())) {
                continue;
            }

            List<String> candidateGroups = getTaskCandidateGroups(task.getId());
            if (canUserAccessTask(task, candidateGroups, username, normalizedRoles, link.getCostCenterCode(), costCenterCode)
                    || hasValidActiveDelegationForInbox(task, username, link.getCostCenterCode(), costCenterCode)) {
                result.add(toTaskDTO(task, link, candidateGroups));
            }
        }
        return applyPagination(result, page, size);
    }

    private boolean hasValidActiveDelegationForInbox(Task task, String username, String instanceCostCenter, String filterCostCenter) {
        if (username == null || username.isBlank()) {
            return false;
        }
        if (filterCostCenter != null && !filterCostCenter.isBlank()
                && instanceCostCenter != null && !filterCostCenter.trim().equalsIgnoreCase(instanceCostCenter)) {
            return false;
        }
        Optional<WorkflowTaskDelegation> activeOpt =
                delegationRepository.findFirstByTaskIdAndStatusOrderByCreatedAtDesc(task.getId(), "ACTIVE");
        if (activeOpt.isEmpty()) {
            return false;
        }
        WorkflowTaskDelegation active = activeOpt.get();
        if (active.getDelegatedTo() == null || !active.getDelegatedTo().equalsIgnoreCase(username)) {
            return false;
        }
        if (active.getExpiresAt() != null && !active.getExpiresAt().isAfter(LocalDateTime.now())) {
            return false;
        }
        try {
            delegateIdentityValidationService.assertActiveIamUser(username);
            return true;
        } catch (AccessDeniedException ex) {
            return false;
        }
    }

    @Override
    @Transactional(readOnly = true)
    public WorkflowTaskSummaryDTO getMyTasksSummary(String username, Set<String> roles, String costCenterCode) {
        List<WorkflowTaskDTO> tasks = getMyTasks(username, roles, costCenterCode, null, null, null, "desc");
        List<WorkflowNotificationDTO> unreadNotifs = getMyNotifications(username, roles, true, null, null, null);

        Map<String, long[]> countsByApp = new LinkedHashMap<>();
        for (WorkflowTaskDTO t : tasks) {
            countsByApp.computeIfAbsent(t.getApplicationCode(), k -> new long[2])[0]++;
        }
        for (WorkflowNotificationDTO n : unreadNotifs) {
            countsByApp.computeIfAbsent(n.getApplicationCode(), k -> new long[2])[1]++;
        }

        List<WorkflowTaskSummaryDTO.ApplicationSummaryDTO> byApp = countsByApp.entrySet().stream()
                .map(e -> WorkflowTaskSummaryDTO.ApplicationSummaryDTO.builder()
                        .applicationCode(e.getKey())
                        .pendingTasks(e.getValue()[0])
                        .unreadNotifications(e.getValue()[1])
                        .build())
                .toList();

        return WorkflowTaskSummaryDTO.builder()
                .totalPendingTasks(tasks.size())
                .unreadNotifications(unreadNotifs.size())
                .byApplication(byApp)
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public WorkflowTaskDTO getTaskDetail(String taskId) {
        Task task = taskService.createTaskQuery().taskId(taskId).singleResult();
        if (task == null) {
            throw new ResourceNotFoundException("Tarea no encontrada o ya fue completada: " + taskId);
        }
        WorkflowInstanceLink link = instanceLinkRepository.findByProcessInstanceId(task.getProcessInstanceId())
                .orElseThrow(() -> new ResourceNotFoundException("Instancia asociada no encontrada: " + task.getProcessInstanceId()));
        List<String> candidateGroups = getTaskCandidateGroups(task.getId());
        var auth = authorizationService.getCurrentAuthentication();
        boolean userMatches = false;
        if (auth != null) {
            Set<String> authRoles = auth.getAuthorities().stream()
                    .map(org.springframework.security.core.GrantedAuthority::getAuthority)
                    .collect(Collectors.toSet());
            userMatches = canUserAccessTask(task, candidateGroups, auth.getName(), normalizeAuthorities(authRoles, null), link.getCostCenterCode(), null);
        }
        authorizationService.assertCanReadTask(link, task.getAssignee(), candidateGroups, userMatches);
        return toTaskDTO(task, link, candidateGroups);
    }

    @Override
    @Transactional
    public WorkflowTaskDTO claimTask(String taskId, String username, Set<String> roles) {
        Task task = taskService.createTaskQuery().taskId(taskId).singleResult();
        if (task == null) {
            throw new ResourceNotFoundException("Tarea no encontrada o ya completada: " + taskId);
        }
        if (task.getAssignee() != null && !task.getAssignee().isBlank() && !task.getAssignee().equals(username)) {
            throw new DuplicateActionException("La tarea " + taskId + " ya fue reclamada por " + task.getAssignee());
        }

        WorkflowInstanceLink link = instanceLinkRepository.findByProcessInstanceId(task.getProcessInstanceId())
                .orElseThrow(() -> new ResourceNotFoundException("Instancia asociada no encontrada"));
        WorkflowAppRegistry app = validateApplication(link.getApplicationCode());
        authorizationService.assertCanAccessApplication(app);
        List<String> candidateGroups = getTaskCandidateGroups(task.getId());
        Set<String> normalizedRoles = normalizeAuthorities(roles, null);

        if (!canUserAccessTask(task, candidateGroups, username, normalizedRoles, link.getCostCenterCode(), null)) {
            throw new AccessDeniedException("El usuario " + username + " no tiene permisos para reclamar la tarea " + task.getName());
        }

        taskService.claim(taskId, username);
        Task updated = taskService.createTaskQuery().taskId(taskId).singleResult();
        return toTaskDTO(updated, link, candidateGroups);
    }

    @Override
    @Transactional
    public WorkflowInstanceDTO completeTask(String taskId, CompleteWorkflowTaskRequest request, String username, Set<String> roles) {
        String idemKey = (request.getIdempotencyKey() != null && !request.getIdempotencyKey().isBlank())
                ? request.getIdempotencyKey().trim()
                : taskId + ":" + username + ":" + request.getAction().trim().toUpperCase();

        if (actionLogRepository.findByIdempotencyKey(idemKey).isPresent()) {
            throw new DuplicateActionException("Acción duplicada detectada para la tarea " + taskId);
        }

        Task initialTask = taskService.createTaskQuery().taskId(taskId).singleResult();
        if (initialTask == null) {
            throw new DuplicateActionException("La tarea " + taskId + " ya fue completada o no está activa");
        }

        // S02-09: verificar vencimiento de delegación bajo demanda antes de autorizar ejecución
        WorkflowTaskDelegation activeDelegation = enforceDelegationExpirationIfNeeded(initialTask);
        if (activeDelegation != null && "EXPIRED".equals(activeDelegation.getStatus())
                && username != null && username.equalsIgnoreCase(activeDelegation.getDelegatedTo())) {
            throw new AccessDeniedException("La delegación temporal sobre la tarea " + taskId + " ha expirado");
        }
        final Task task = taskService.createTaskQuery().taskId(taskId).singleResult();

        WorkflowInstanceLink link = instanceLinkRepository.findByProcessInstanceId(task.getProcessInstanceId())
                .orElseThrow(() -> new ResourceNotFoundException("Instancia de proceso no encontrada: " + task.getProcessInstanceId()));
        WorkflowAppRegistry app = validateApplication(link.getApplicationCode());
        List<String> candidateGroups = getTaskCandidateGroups(task.getId());
        Set<String> normalizedRoles = normalizeAuthorities(roles, null);
        if (username == null || username.isBlank() || "anonymousUser".equalsIgnoreCase(username)
                || normalizedRoles.stream().allMatch("ROLE_SERVICE"::equals)) {
            throw new AccessDeniedException("Una identidad técnica no puede completar tareas humanas de workflow");
        }

        boolean isActiveDelegate = activeDelegation != null
                && "ACTIVE".equals(activeDelegation.getStatus())
                && username.equalsIgnoreCase(activeDelegation.getDelegatedTo());

        if (isActiveDelegate) {
            delegateIdentityValidationService.assertActiveIamUser(username);
            delegateIdentityValidationService.assertTitularStillAuthorized(activeDelegation.getOriginalOwner(), candidateGroups);
        } else {
            authorizationService.assertCanAccessApplication(app);
        }

        if (!isActiveDelegate && !canUserAccessTask(task, candidateGroups, username, normalizedRoles, link.getCostCenterCode(), null)) {
            throw new AccessDeniedException("El usuario " + username + " no está autorizado para ejecutar la tarea " + task.getName());
        }

        boolean isApprovalTask = candidateGroups.stream().anyMatch(g -> g.contains("_AUT_") || g.contains("_VOBO_"))
                || task.getTaskDefinitionKey().startsWith("ut_autorizacion_");
        if (isApprovalTask && username.equalsIgnoreCase(link.getRequestedBy())) {
            throw new AccessDeniedException("Segregación de funciones: el solicitante no puede aprobar su propia solicitud");
        }

        String action = request.getAction().trim().toUpperCase();
        List<String> allowedActions = determineAllowedActions(task.getTaskDefinitionKey(), candidateGroups);
        if (!allowedActions.contains(action)) {
            throw new BusinessException("La acción '" + action + "' no está permitida para la actividad '" + task.getName()
                    + "'. Acciones permitidas: " + allowedActions);
        }

        if (("REJECT".equals(action) || "RETURN".equals(action))
                && (request.getComment() == null || request.getComment().isBlank())) {
            throw new BusinessException("El comentario es obligatorio al rechazar o devolver una tarea");
        }

        Map<String, Object> currentVars = new HashMap<>(runtimeService.getVariables(link.getProcessInstanceId()));
        if (request.getVariables() != null) {
            // Filtrar y aplicar variables de negocio permitidas + controlar variables de aprobación desde el motor
            for (Map.Entry<String, Object> entry : request.getVariables().entrySet()) {
                currentVars.put(entry.getKey(), entry.getValue());
            }
        }

        // Aplicar determinísticamente variables estándar genéricas y adaptador legacy aislado si corresponde
        applyGatewayControlVariables(link.getProcessDefinitionKey(), task.getTaskDefinitionKey(), action, username, currentVars);

        String auditComment = request.getComment() != null ? request.getComment().trim() : null;
        if (isActiveDelegate && activeDelegation != null) {
            String delegationPrefix = "APPROVE".equals(action)
                    ? "Aprobado por " + username + ", en representación de " + activeDelegation.getOriginalOwner()
                    : "Acción " + action + " ejecutada por " + username + ", en representación de " + activeDelegation.getOriginalOwner();
            auditComment = (auditComment != null && !auditComment.isBlank())
                    ? delegationPrefix + " — " + auditComment
                    : delegationPrefix;
        }

        if (auditComment != null && !auditComment.isBlank()) {
            taskService.addComment(taskId, link.getProcessInstanceId(), auditComment);
        }

        // Guardar log de auditoría de tarea con clave de idempotencia única (flush inmediato para detectar colisión)
        WorkflowTaskActionLog logEntry = WorkflowTaskActionLog.builder()
                .processInstanceId(link.getProcessInstanceId())
                .taskId(taskId)
                .taskDefinitionKey(task.getTaskDefinitionKey())
                .taskName(task.getName())
                .actionType(action)
                .performedBy(username)
                .performedRole(truncatePerformedRole(normalizedRoles))
                .comment(auditComment)
                .idempotencyKey(idemKey)
                .createdAt(LocalDateTime.now())
                .build();
        try {
            actionLogRepository.saveAndFlush(logEntry);
        } catch (DataIntegrityViolationException ex) {
            TransactionTemplate txRead = new TransactionTemplate(transactionManager);
            txRead.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            txRead.setReadOnly(true);
            Boolean alreadyExists = txRead.execute(s -> actionLogRepository.findByIdempotencyKey(idemKey).isPresent());
            if (Boolean.TRUE.equals(alreadyExists)) {
                throw new DuplicateActionException("Acción duplicada detectada en concurrencia para la tarea " + taskId);
            }
            throw ex;
        }

        if (task.getDelegationState() == DelegationState.PENDING) {
            taskService.resolveTask(taskId, currentVars);
        }
        taskService.complete(taskId, currentVars);

        if (activeDelegation != null && "ACTIVE".equals(activeDelegation.getStatus())) {
            activeDelegation.setStatus("COMPLETED");
            delegationRepository.save(activeDelegation);
        }

        // Actualizar estado del link de instancia tras la transición BPMN
        boolean stillRunning = runtimeService.createProcessInstanceQuery()
                .processInstanceId(link.getProcessInstanceId())
                .count() > 0;

        List<Task> nextTasks = stillRunning
                ? taskService.createTaskQuery().processInstanceId(link.getProcessInstanceId()).orderByTaskCreateTime().asc().list()
                : List.of();

        if (!stillRunning || nextTasks.isEmpty()) {
            link.setStatus("COMPLETED");
            link.setCurrentActivityId(null);
            link.setCurrentActivityName("Finalizado");
            link.setCompletedAt(LocalDateTime.now());
        } else {
            // S02-10: aplicar suplencias programadas activas únicamente a tareas con titular nominal
            substitutionService.applyActiveSubstitutionsToTasks(link, nextTasks);
            nextTasks = taskService.createTaskQuery().processInstanceId(link.getProcessInstanceId()).orderByTaskCreateTime().asc().list();
            link.setStatus("ACTIVE");
            link.setCurrentActivityId(nextTasks.get(0).getTaskDefinitionKey());
            link.setCurrentActivityName(nextTasks.get(0).getName());
        }

        if (currentVars.containsKey("costCenterCode") && currentVars.get("costCenterCode") != null) {
            link.setCostCenterCode(String.valueOf(currentVars.get("costCenterCode")));
        }
        link.setVariablesJson(toJson(currentVars));
        WorkflowInstanceLink updatedLink = instanceLinkRepository.save(link);

        if ("REJECT".equals(action) || "RETURN".equals(action)) {
            String eventType = "REJECT".equals(action) ? "TASK_REJECTED" : "TASK_RETURNED";
            createLifecycleNotification(
                    updatedLink,
                    taskId,
                    eventType,
                    updatedLink.getRequestedBy(),
                    "Solicitud " + ("REJECT".equals(action) ? "rechazada" : "devuelta") + ": " + task.getName(),
                    "Folio/Referencia " + updatedLink.getBusinessKey() + " fue "
                            + ("REJECT".equals(action) ? "rechazada" : "devuelta")
                            + " por " + username + ". Comentario: " + request.getComment().trim(),
                    updatedLink.getProcessInstanceId() + ":" + taskId + ":" + eventType + ":USER:" + updatedLink.getRequestedBy());
        }
        if ("COMPLETED".equals(updatedLink.getStatus())) {
            createLifecycleNotification(
                    updatedLink,
                    taskId,
                    "PROCESS_COMPLETED",
                    updatedLink.getRequestedBy(),
                    "Proceso finalizado: " + updatedLink.getProcessDefinitionKey(),
                    "Folio/Referencia " + updatedLink.getBusinessKey() + " ha completado su flujo de aprobación.",
                    updatedLink.getProcessInstanceId() + ":PROCESS_COMPLETED:USER:" + updatedLink.getRequestedBy());
        }

        createNotificationsForTasks(updatedLink, nextTasks);
        return buildInstanceDTO(updatedLink);
    }

    @Override
    @Transactional(readOnly = true)
    public byte[] getInstanceDiagram(String processInstanceId) {
        WorkflowInstanceLink link = instanceLinkRepository.findByProcessInstanceId(processInstanceId)
                .orElseThrow(() -> new ResourceNotFoundException("Instancia de workflow no encontrada: " + processInstanceId));
        authorizationService.assertCanReadInstance(link);

        HistoricProcessInstance hpi = historyService.createHistoricProcessInstanceQuery()
                .processInstanceId(processInstanceId)
                .singleResult();
        if (hpi == null) {
            throw new ResourceNotFoundException("Instancia histórica no encontrada: " + processInstanceId);
        }

        BpmnModel model = repositoryService.getBpmnModel(hpi.getProcessDefinitionId());
        ensureGraphicCoordinates(model);

        List<String> activeActivityIds = runtimeService.createProcessInstanceQuery()
                .processInstanceId(processInstanceId).count() > 0
                ? runtimeService.getActiveActivityIds(processInstanceId)
                : List.of();

        try (InputStream is = new DefaultProcessDiagramGenerator()
                .generateDiagram(model, "png", activeActivityIds, List.of(), "SansSerif", "SansSerif", "SansSerif", null, 1.0, true)) {
            return is.readAllBytes();
        } catch (Exception e) {
            log.error("Error generando diagrama BPMN para {}: {}", processInstanceId, e.getMessage(), e);
            throw new BusinessException("No se pudo generar el diagrama del proceso: " + e.getMessage());
        }
    }

    @Override
    @Transactional(readOnly = true)
    public String getInstanceBpmnXml(String processInstanceId) {
        WorkflowInstanceLink link = instanceLinkRepository.findByProcessInstanceId(processInstanceId)
                .orElseThrow(() -> new ResourceNotFoundException("Instancia no encontrada: " + processInstanceId));
        authorizationService.assertCanReadInstance(link);
        HistoricProcessInstance hpi = historyService.createHistoricProcessInstanceQuery()
                .processInstanceId(processInstanceId)
                .singleResult();
        if (hpi == null) {
            throw new ResourceNotFoundException("Instancia no encontrada: " + processInstanceId);
        }
        ProcessDefinition def = repositoryService.createProcessDefinitionQuery()
                .processDefinitionId(hpi.getProcessDefinitionId())
                .singleResult();
        try (InputStream is = repositoryService.getResourceAsStream(def.getDeploymentId(), def.getResourceName())) {
            return new String(is.readAllBytes(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new BusinessException("Error al obtener XML BPMN: " + e.getMessage());
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<WorkflowNotificationDTO> getMyNotifications(String username, Set<String> roles) {
        return getMyNotifications(username, roles, false, null, null, null);
    }

    @Override
    @Transactional(readOnly = true)
    public List<WorkflowNotificationDTO> getMyNotifications(String username, Set<String> roles, boolean unreadOnly,
                                                            String applicationCode, Integer page, Integer size) {
        Set<String> matchableRoles = buildMatchableRoles(roles);
        List<String> queryRoles = matchableRoles.isEmpty() ? List.of("__NONE__") : new ArrayList<>(matchableRoles);

        Map<Long, LocalDateTime> readByUser = notificationReadRepository.findByUsername(username).stream()
                .collect(Collectors.toMap(WorkflowNotificationRead::getNotificationId, WorkflowNotificationRead::getReadAt, (a, b) -> a));

        List<WorkflowNotificationDTO> filtered = notificationRepository
                .findByRecipientUserOrRecipientRoleInOrderByCreatedAtDesc(username, queryRoles)
                .stream()
                .filter(n -> isNotificationAccessibleToUser(n, username, matchableRoles))
                .filter(n -> applicationCode == null || applicationCode.isBlank()
                        || applicationCode.trim().equalsIgnoreCase(n.getApplicationCode()))
                .map(n -> toNotificationDTOForUser(n, readByUser))
                .filter(dto -> !unreadOnly || !dto.isReadFlag())
                .toList();

        return applyPagination(filtered, page, size);
    }

    @Override
    @Transactional
    public WorkflowNotificationDTO markNotificationAsRead(Long notificationId, String username, Set<String> roles) {
        WorkflowNotification notif = notificationRepository.findById(notificationId)
                .orElseThrow(() -> new ResourceNotFoundException("Notificación no encontrada: " + notificationId));

        Set<String> matchableRoles = buildMatchableRoles(roles);
        if (!isNotificationAccessibleToUser(notif, username, matchableRoles)) {
            throw new AccessDeniedException("Acceso denegado a la notificación solicitada");
        }

        LocalDateTime readAt;
        if (notif.getRecipientUser() != null && !notif.getRecipientUser().isBlank()) {
            // Notificación individual: actualizar read_flag y registrar lectura idempotente
            if (!Boolean.TRUE.equals(notif.getReadFlag())) {
                notif.setReadFlag(true);
                notif.setReadAt(LocalDateTime.now());
                notif = notificationRepository.save(notif);
            }
            readAt = notif.getReadAt();
        } else {
            // Notificación compartida por candidateGroup: registrar lectura individual en workflow_notification_read
            // en transacción REQUIRES_NEW para manejar reintentos concurrentes de forma idempotente sin ensuciar la transacción.
            TransactionTemplate txNew = new TransactionTemplate(transactionManager);
            txNew.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            WorkflowNotificationRead readRecord;
            try {
                readRecord = txNew.execute(status -> notificationReadRepository
                        .findByNotificationIdAndUsername(notificationId, username)
                        .orElseGet(() -> notificationReadRepository.saveAndFlush(WorkflowNotificationRead.builder()
                                .notificationId(notificationId)
                                .username(username)
                                .readAt(LocalDateTime.now())
                                .build())));
            } catch (DataIntegrityViolationException ex) {
                readRecord = txNew.execute(status -> notificationReadRepository
                        .findByNotificationIdAndUsername(notificationId, username)
                        .orElseThrow(() -> ex));
            }
            readAt = readRecord.getReadAt();
        }

        return WorkflowNotificationDTO.builder()
                .id(notif.getId())
                .applicationCode(notif.getApplicationCode())
                .processInstanceId(notif.getProcessInstanceId())
                .taskId(notif.getTaskId())
                .recipientUser(notif.getRecipientUser())
                .recipientRole(notif.getRecipientRole())
                .costCenterCode(notif.getCostCenterCode())
                .eventType(notif.getEventType())
                .title(notif.getTitle())
                .message(notif.getMessage())
                .readFlag(true)
                .readAt(readAt)
                .createdAt(notif.getCreatedAt())
                .build();
    }

    // =========================================================================
    // MÉTODOS PRIVADOS DE SOPORTE Y REGLAS DEL MOTOR
    // =========================================================================

    private void applyGatewayControlVariables(String processDefinitionKey,
                                              String taskDefinitionKey,
                                              String action,
                                              String performedBy,
                                              Map<String, Object> vars) {
        boolean isApproved = "APPROVE".equalsIgnoreCase(action) || "COMPLETE".equalsIgnoreCase(action);

        // Variables estándar agnósticas disponibles para cualquier BPMN corporativo
        vars.put("approved", isApproved);
        vars.put("lastAction", action.toUpperCase());
        vars.put("lastTaskKey", taskDefinitionKey);
        vars.put("lastPerformedBy", performedBy);

        // Adaptador aislado de compatibilidad hacia atrás para EVALUACION_PROVEEDORES (Sprint 1)
        if (legacyEvaluacionAdapter.supports(processDefinitionKey)) {
            legacyEvaluacionAdapter.applyLegacyVariables(taskDefinitionKey, action, vars);
        }
    }

    private List<String> determineAllowedActions(String taskDefinitionKey, List<String> candidateGroups) {
        boolean isApprovalByGroup = candidateGroups != null && candidateGroups.stream()
                .anyMatch(g -> g != null && (g.contains("_AUT_") || g.contains("_VOBO_")));
        boolean isApprovalByKey = taskDefinitionKey != null && taskDefinitionKey.startsWith("ut_autorizacion_");
        if (isApprovalByGroup || isApprovalByKey) {
            return List.of("APPROVE", "REJECT", "RETURN");
        }
        return List.of("COMPLETE");
    }

    private boolean canUserAccessTask(Task task,
                                      List<String> candidateGroups,
                                      String username,
                                      Set<String> normalizedRoles,
                                      String instanceCostCenter,
                                      String filterCostCenter) {
        if (filterCostCenter != null && !filterCostCenter.isBlank()
                && instanceCostCenter != null && !filterCostCenter.trim().equalsIgnoreCase(instanceCostCenter)) {
            return false;
        }
        if (task.getAssignee() != null && !task.getAssignee().isBlank()
                && !task.getAssignee().equalsIgnoreCase(username)) {
            return false;
        }
        for (String group : candidateGroups) {
            String normGroup = group.startsWith("ROLE_") || group.startsWith("CC_") ? group : "ROLE_" + group.toUpperCase();
            if (normalizedRoles.contains(normGroup)) {
                return true;
            }
        }
        return false;
    }

    private Set<String> normalizeAuthorities(Collection<String> rawRoles, String costCenterCode) {
        Set<String> set = new LinkedHashSet<>();
        if (rawRoles != null) {
            for (String r : rawRoles) {
                if (r != null && !r.isBlank()) {
                    String clean = r.trim();
                    if (clean.startsWith("ROLE_") || clean.startsWith("CC_")) {
                        set.add(clean);
                    } else {
                        set.add("ROLE_" + clean.toUpperCase());
                    }
                }
            }
        }
        if (costCenterCode != null && !costCenterCode.isBlank()) {
            set.add("CC_" + costCenterCode.trim());
        }
        return set;
    }

    private List<String> getTaskCandidateGroups(String taskId) {
        try {
            List<IdentityLink> links = taskService.getIdentityLinksForTask(taskId);
            return links.stream()
                    .filter(l -> "candidate".equalsIgnoreCase(l.getType()) && l.getGroupId() != null)
                    .map(IdentityLink::getGroupId)
                    .distinct()
                    .toList();
        } catch (Exception e) {
            return List.of();
        }
    }

    private WorkflowInstanceDTO buildInstanceDTO(WorkflowInstanceLink link) {
        Map<String, Object> variables = new LinkedHashMap<>();
        boolean running = runtimeService.createProcessInstanceQuery()
                .processInstanceId(link.getProcessInstanceId())
                .count() > 0;
        if (running) {
            variables.putAll(runtimeService.getVariables(link.getProcessInstanceId()));
        } else {
            List<HistoricVariableInstance> hVars = historyService.createHistoricVariableInstanceQuery()
                    .processInstanceId(link.getProcessInstanceId())
                    .list();
            for (HistoricVariableInstance hv : hVars) {
                if (hv.getValue() != null) {
                    variables.put(hv.getVariableName(), hv.getValue());
                }
            }
            if (variables.isEmpty() && link.getVariablesJson() != null) {
                variables.putAll(fromJson(link.getVariablesJson()));
            }
        }

        List<WorkflowTaskDTO> activeTasks = running
                ? taskService.createTaskQuery()
                .processInstanceId(link.getProcessInstanceId())
                .orderByTaskCreateTime().asc()
                .list().stream()
                .map(t -> toTaskDTO(t, link, getTaskCandidateGroups(t.getId())))
                .toList()
                : List.of();

        return WorkflowInstanceDTO.builder()
                .linkId(link.getId())
                .applicationCode(link.getApplicationCode())
                .processDefinitionKey(link.getProcessDefinitionKey())
                .processDefinitionVersion(link.getProcessDefinitionVersion())
                .businessKey(link.getBusinessKey())
                .businessEntityType(link.getBusinessEntityType())
                .businessEntityId(link.getBusinessEntityId())
                .processInstanceId(link.getProcessInstanceId())
                .requestedBy(link.getRequestedBy())
                .costCenterCode(link.getCostCenterCode())
                .status(link.getStatus())
                .currentActivityId(link.getCurrentActivityId())
                .currentActivityName(link.getCurrentActivityName())
                .variables(variables)
                .activeTasks(activeTasks)
                .createdAt(link.getCreatedAt())
                .completedAt(link.getCompletedAt())
                .build();
    }

    private WorkflowTaskDTO toTaskDTO(Task task, WorkflowInstanceLink link, List<String> candidateGroups) {
        Map<String, Object> vars = runtimeService.getVariables(task.getProcessInstanceId());
        return WorkflowTaskDTO.builder()
                .taskId(task.getId())
                .processInstanceId(task.getProcessInstanceId())
                .processDefinitionKey(link.getProcessDefinitionKey())
                .applicationCode(link.getApplicationCode())
                .businessKey(link.getBusinessKey())
                .businessEntityType(link.getBusinessEntityType())
                .businessEntityId(link.getBusinessEntityId())
                .taskDefinitionKey(task.getTaskDefinitionKey())
                .name(task.getName())
                .description(task.getDescription())
                .assignee(task.getAssignee())
                .candidateGroups(candidateGroups)
                .costCenterCode(link.getCostCenterCode())
                .allowedActions(determineAllowedActions(task.getTaskDefinitionKey(), candidateGroups))
                .processVariables(vars)
                .createdAt(toLocalDateTime(task.getCreateTime()))
                .build();
    }

    private void createNotificationsForTasks(WorkflowInstanceLink link, List<Task> tasks) {
        for (Task t : tasks) {
            if (t.getAssignee() != null && !t.getAssignee().isBlank()) {
                String dedupKey = link.getProcessInstanceId() + ":" + t.getId() + ":TASK_ASSIGNED:USER:" + t.getAssignee();
                saveNotificationIfAbsent(WorkflowNotification.builder()
                        .applicationCode(link.getApplicationCode())
                        .processInstanceId(link.getProcessInstanceId())
                        .taskId(t.getId())
                        .recipientUser(t.getAssignee())
                        .recipientRole(null)
                        .costCenterCode(link.getCostCenterCode())
                        .eventType("TASK_ASSIGNED")
                        .dedupKey(dedupKey)
                        .title("Nueva tarea pendiente: " + t.getName())
                        .message("Folio/Referencia " + link.getBusinessKey() + " requiere atención en la actividad '" + t.getName() + "'.")
                        .readFlag(false)
                        .createdAt(LocalDateTime.now())
                        .build());
            } else {
                List<String> groups = getTaskCandidateGroups(t.getId());
                for (String group : groups) {
                    if (group == null || group.isBlank()) {
                        continue;
                    }
                    String cleanGroup = group.trim();
                    String dedupKey = link.getProcessInstanceId() + ":" + t.getId() + ":TASK_ASSIGNED:ROLE:" + cleanGroup;
                    saveNotificationIfAbsent(WorkflowNotification.builder()
                            .applicationCode(link.getApplicationCode())
                            .processInstanceId(link.getProcessInstanceId())
                            .taskId(t.getId())
                            .recipientUser(null)
                            .recipientRole(cleanGroup)
                            .costCenterCode(link.getCostCenterCode())
                            .eventType("TASK_ASSIGNED")
                            .dedupKey(dedupKey)
                            .title("Nueva tarea pendiente: " + t.getName())
                            .message("Folio/Referencia " + link.getBusinessKey() + " requiere atención en la actividad '" + t.getName() + "'.")
                            .readFlag(false)
                            .createdAt(LocalDateTime.now())
                            .build());
                }
            }
        }
    }

    private void createLifecycleNotification(WorkflowInstanceLink link,
                                             String taskId,
                                             String eventType,
                                             String recipientUser,
                                             String title,
                                             String message,
                                             String dedupKey) {
        if (recipientUser == null || recipientUser.isBlank()) {
            return;
        }
        saveNotificationIfAbsent(WorkflowNotification.builder()
                .applicationCode(link.getApplicationCode())
                .processInstanceId(link.getProcessInstanceId())
                .taskId(taskId)
                .recipientUser(recipientUser)
                .recipientRole(null)
                .costCenterCode(link.getCostCenterCode())
                .eventType(eventType)
                .dedupKey(dedupKey)
                .title(title)
                .message(message)
                .readFlag(false)
                .createdAt(LocalDateTime.now())
                .build());
    }

    private void saveNotificationIfAbsent(WorkflowNotification notification) {
        // Participa en la transacción de negocio vigente (PROPAGATION_REQUIRED) para garantizar
        // atomicidad completa con Flowable, workflow_instance_link y workflow_task_action_log.
        if (notification.getDedupKey() != null && notificationRepository.existsByDedupKey(notification.getDedupKey())) {
            return;
        }
        notificationRepository.save(notification);
    }

    private Set<String> buildMatchableRoles(Collection<String> rawRoles) {
        Set<String> roles = new LinkedHashSet<>();
        if (rawRoles != null) {
            for (String r : rawRoles) {
                if (r != null && !r.isBlank()) {
                    String clean = r.trim();
                    roles.add(clean);
                    roles.add(clean.toUpperCase());
                    if (clean.startsWith("ROLE_")) {
                        roles.add(clean.substring("ROLE_".length()));
                    } else if (!clean.startsWith("CC_")) {
                        roles.add("ROLE_" + clean.toUpperCase());
                    }
                }
            }
        }
        return roles;
    }

    private boolean isNotificationAccessibleToUser(WorkflowNotification n, String username, Set<String> matchableRoles) {
        if (n.getRecipientUser() != null && !n.getRecipientUser().isBlank()) {
            return n.getRecipientUser().equalsIgnoreCase(username);
        }
        return n.getRecipientRole() != null && matchableRoles.contains(n.getRecipientRole());
    }

    private WorkflowNotificationDTO toNotificationDTOForUser(WorkflowNotification n, Map<Long, LocalDateTime> readByUser) {
        boolean isIndividualRead = n.getRecipientUser() != null && !n.getRecipientUser().isBlank() && Boolean.TRUE.equals(n.getReadFlag());
        boolean isPerUserRead = readByUser.containsKey(n.getId());
        boolean effectiveRead = isIndividualRead || isPerUserRead;
        LocalDateTime effectiveReadAt = isPerUserRead ? readByUser.get(n.getId()) : (isIndividualRead ? n.getReadAt() : null);

        return WorkflowNotificationDTO.builder()
                .id(n.getId())
                .applicationCode(n.getApplicationCode())
                .processInstanceId(n.getProcessInstanceId())
                .taskId(n.getTaskId())
                .recipientUser(n.getRecipientUser())
                .recipientRole(n.getRecipientRole())
                .costCenterCode(n.getCostCenterCode())
                .eventType(n.getEventType())
                .title(n.getTitle())
                .message(n.getMessage())
                .readFlag(effectiveRead)
                .readAt(effectiveReadAt)
                .createdAt(n.getCreatedAt())
                .build();
    }

    private <T> List<T> applyPagination(List<T> items, Integer page, Integer size) {
        if (page == null || size == null || size <= 0) {
            return items;
        }
        int safePage = Math.max(0, page);
        int fromIndex = safePage * size;
        if (fromIndex >= items.size()) {
            return List.of();
        }
        int toIndex = Math.min(fromIndex + size, items.size());
        return items.subList(fromIndex, toIndex);
    }

    private WorkflowAppRegistry validateApplication(String applicationCode) {
        return appRegistryRepository.findByApplicationCodeAndActiveTrue(applicationCode.trim().toUpperCase())
                .orElseThrow(() -> new AccessDeniedException("Aplicación no registrada o inactiva en ms-workflow: " + applicationCode));
    }

    private Set<String> parseAllowedKeys(String raw) {
        if (raw == null || raw.isBlank()) {
            return Set.of();
        }
        return Arrays.stream(raw.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toSet());
    }

    private void ensureGraphicCoordinates(BpmnModel model) {
        Map<String, GraphicInfo> locations = model.getLocationMap();
        Map<String, List<GraphicInfo>> flowLocations = model.getFlowLocationMap();
        int col = 0;
        int row = 0;
        for (Process process : model.getProcesses()) {
            for (FlowElement element : process.getFlowElements()) {
                if (element instanceof FlowNode node) {
                    GraphicInfo gi = locations.get(node.getId());
                    if (gi == null) {
                        gi = new GraphicInfo();
                        gi.setX(50 + col * 210);
                        gi.setY(50 + row * 130);
                        gi.setWidth(node instanceof Event ? 36 : node instanceof Gateway ? 50 : 140);
                        gi.setHeight(node instanceof Event ? 36 : node instanceof Gateway ? 50 : 70);
                        locations.put(node.getId(), gi);
                        col++;
                        if (col > 4) {
                            col = 0;
                            row++;
                        }
                    }
                }
            }
            for (FlowElement element : process.getFlowElements()) {
                if (element instanceof SequenceFlow flow) {
                    List<GraphicInfo> pts = flowLocations.get(flow.getId());
                    if ((pts == null || pts.isEmpty())
                            && locations.containsKey(flow.getSourceRef())
                            && locations.containsKey(flow.getTargetRef())) {
                        GraphicInfo src = locations.get(flow.getSourceRef());
                        GraphicInfo tgt = locations.get(flow.getTargetRef());
                        GraphicInfo p1 = new GraphicInfo();
                        p1.setX(src.getX() + src.getWidth() / 2);
                        p1.setY(src.getY() + src.getHeight() / 2);
                        GraphicInfo p2 = new GraphicInfo();
                        p2.setX(tgt.getX() + tgt.getWidth() / 2);
                        p2.setY(tgt.getY() + tgt.getHeight() / 2);
                        flowLocations.put(flow.getId(), List.of(p1, p2));
                    }
                }
            }
        }
    }

    private String toJson(Map<String, Object> map) {
        try {
            return objectMapper.writeValueAsString(map);
        } catch (Exception e) {
            return "{}";
        }
    }

    private Map<String, Object> fromJson(String json) {
        try {
            return objectMapper.readValue(json, new TypeReference<>() {});
        } catch (Exception e) {
            return Map.of();
        }
    }

    private String truncatePerformedRole(Set<String> normalizedRoles) {
        if (normalizedRoles == null || normalizedRoles.isEmpty()) {
            return null;
        }
        String joined = String.join(",", normalizedRoles);
        return joined.length() <= 120 ? joined : joined.substring(0, 120);
    }

    private LocalDateTime toLocalDateTime(Date date) {
        if (date == null) {
            return null;
        }
        return LocalDateTime.ofInstant(date.toInstant(), ZoneId.systemDefault());
    }

    // =========================================================================
    // S02-09: Delegación temporal, reasignación administrativa, revocación y vencimiento
    // =========================================================================

    @Override
    @Transactional
    public WorkflowTaskDelegationDTO delegateTask(String taskId,
                                                  DelegateWorkflowTaskRequest request,
                                                  String username,
                                                  Set<String> roles) {
        Task task = taskService.createTaskQuery().taskId(taskId).singleResult();
        if (task == null) {
            throw new ResourceNotFoundException("Tarea no encontrada o ya completada: " + taskId);
        }
        enforceDelegationExpirationIfNeeded(task);
        task = taskService.createTaskQuery().taskId(taskId).singleResult();

        WorkflowInstanceLink link = instanceLinkRepository.findByProcessInstanceId(task.getProcessInstanceId())
                .orElseThrow(() -> new ResourceNotFoundException("Instancia asociada no encontrada"));
        WorkflowAppRegistry app = validateApplication(link.getApplicationCode());
        authorizationService.assertCanAccessApplication(app);

        List<String> candidateGroups = getTaskCandidateGroups(task.getId());
        Set<String> normalizedRoles = normalizeAuthorities(roles, null);
        boolean isAdmin = normalizedRoles.contains("ROLE_WORKFLOW_ADMIN") || normalizedRoles.contains("WORKFLOW_ADMIN");
        if (!isAdmin && !canUserAccessTask(task, candidateGroups, username, normalizedRoles, link.getCostCenterCode(), null)) {
            throw new AccessDeniedException("El usuario " + username + " no está autorizado para delegar la tarea " + task.getName());
        }

        if (request.getExpiresAt() != null && !request.getExpiresAt().isAfter(LocalDateTime.now())) {
            throw new BusinessException("La fecha de vencimiento de la delegación debe ser futura");
        }

        String delegateUser = request.getDelegateUsername().trim();
        if (delegateUser.equalsIgnoreCase(username)) {
            throw new BusinessException("No es posible delegar una tarea a uno mismo");
        }
        // Regla 7: prohibir subdelegación de una tarea recibida por delegación
        if (delegationRepository.findFirstByTaskIdAndStatusOrderByCreatedAtDesc(taskId, "ACTIVE")
                .filter(d -> username != null && username.equalsIgnoreCase(d.getDelegatedTo()))
                .isPresent()) {
            throw new AccessDeniedException("No se permite subdelegar una tarea recibida por delegación");
        }

        boolean isApprovalTask = candidateGroups.stream().anyMatch(g -> g.contains("_AUT_") || g.contains("_VOBO_"))
                || task.getTaskDefinitionKey().startsWith("ut_autorizacion_");
        delegateIdentityValidationService.assertEligibleDelegatedTarget(
                delegateUser, link.getRequestedBy(), isApprovalTask);

        String originalOwner = (task.getOwner() != null && !task.getOwner().isBlank())
                ? task.getOwner()
                : (task.getAssignee() != null && !task.getAssignee().isBlank() ? task.getAssignee() : username);

        delegationRepository.findFirstByTaskIdAndStatusOrderByCreatedAtDesc(taskId, "ACTIVE").ifPresent(prev -> {
            prev.setStatus("REVOKED");
            prev.setRevokedBy(username);
            prev.setRevokedAt(LocalDateTime.now());
            prev.setRevocationReason("Reemplazada por nueva delegación");
            delegationRepository.save(prev);
        });

        taskService.setOwner(taskId, originalOwner);
        taskService.delegateTask(taskId, delegateUser);

        LocalDateTime now = LocalDateTime.now();
        WorkflowTaskDelegation saved = delegationRepository.save(WorkflowTaskDelegation.builder()
                .taskId(taskId)
                .processInstanceId(link.getProcessInstanceId())
                .processDefinitionKey(link.getProcessDefinitionKey())
                .applicationCode(link.getApplicationCode())
                .delegationType("DELEGATION")
                .originalOwner(originalOwner)
                .delegatedTo(delegateUser)
                .authorizedBy(username)
                .reason(request.getReason().trim())
                .status("ACTIVE")
                .startsAt(now)
                .expiresAt(request.getExpiresAt())
                .createdAt(now)
                .build());

        actionLogRepository.save(WorkflowTaskActionLog.builder()
                .processInstanceId(link.getProcessInstanceId())
                .taskId(taskId)
                .taskDefinitionKey(task.getTaskDefinitionKey())
                .taskName(task.getName())
                .actionType("DELEGATE")
                .performedBy(username)
                .performedRole(truncatePerformedRole(normalizedRoles))
                .comment("Delegada a " + delegateUser + " (titular: " + originalOwner + "): " + request.getReason().trim())
                .idempotencyKey(taskId + ":DELEGATE:" + saved.getId())
                .createdAt(now)
                .build());

        saveNotificationIfAbsent(WorkflowNotification.builder()
                .applicationCode(link.getApplicationCode())
                .processInstanceId(link.getProcessInstanceId())
                .taskId(taskId)
                .recipientUser(delegateUser)
                .costCenterCode(link.getCostCenterCode())
                .eventType("TASK_DELEGATED")
                .dedupKey(link.getProcessInstanceId() + ":" + taskId + ":TASK_DELEGATED:" + saved.getId())
                .title("Tarea delegada: " + task.getName())
                .message("El usuario " + username + " delegó la tarea '" + task.getName() + "' (folio " + link.getBusinessKey() + "). Motivo: " + request.getReason().trim())
                .readFlag(false)
                .createdAt(now)
                .build());

        return toDelegationDTO(saved);
    }

    @Override
    @Transactional
    public WorkflowTaskDelegationDTO reassignTask(String taskId,
                                                  ReassignWorkflowTaskRequest request,
                                                  String username,
                                                  Set<String> roles) {
        Set<String> normalizedRoles = normalizeAuthorities(roles, null);
        boolean isAdmin = normalizedRoles.contains("ROLE_WORKFLOW_ADMIN")
                || normalizedRoles.contains("WORKFLOW_ADMIN")
                || normalizedRoles.contains("ROLE_SERVICE")
                || normalizedRoles.contains("WORKFLOW_SERVICE_INTERNAL");
        if (!isAdmin) {
            throw new AccessDeniedException("Solo un administrador autorizado puede ejecutar reasignaciones administrativas");
        }

        Task task = taskService.createTaskQuery().taskId(taskId).singleResult();
        if (task == null) {
            throw new ResourceNotFoundException("Tarea no encontrada o ya completada: " + taskId);
        }

        WorkflowInstanceLink link = instanceLinkRepository.findByProcessInstanceId(task.getProcessInstanceId())
                .orElseThrow(() -> new ResourceNotFoundException("Instancia asociada no encontrada"));
        WorkflowAppRegistry app = validateApplication(link.getApplicationCode());
        authorizationService.assertCanAccessApplication(app);

        List<String> candidateGroups = getTaskCandidateGroups(task.getId());
        String newAssignee = request.getNewAssignee().trim();
        boolean isApprovalTask = candidateGroups.stream().anyMatch(g -> g.contains("_AUT_") || g.contains("_VOBO_"))
                || task.getTaskDefinitionKey().startsWith("ut_autorizacion_");
        delegateIdentityValidationService.assertEligibleTargetUser(
                newAssignee, link.getRequestedBy(), isApprovalTask, candidateGroups, request.getNewAssigneeAuthorities());

        String previousAssignee = task.getAssignee();
        LocalDateTime now = LocalDateTime.now();

        delegationRepository.findFirstByTaskIdAndStatusOrderByCreatedAtDesc(taskId, "ACTIVE").ifPresent(prev -> {
            prev.setStatus("REVOKED");
            prev.setRevokedBy(username);
            prev.setRevokedAt(now);
            prev.setRevocationReason("Reemplazada por reasignación administrativa");
            delegationRepository.save(prev);
        });

        if (task.getOwner() != null) {
            taskService.setOwner(taskId, null);
        }
        taskService.setAssignee(taskId, newAssignee);

        WorkflowTaskDelegation saved = delegationRepository.save(WorkflowTaskDelegation.builder()
                .taskId(taskId)
                .processInstanceId(link.getProcessInstanceId())
                .processDefinitionKey(link.getProcessDefinitionKey())
                .applicationCode(link.getApplicationCode())
                .delegationType("REASSIGNMENT")
                .originalOwner(previousAssignee)
                .delegatedTo(newAssignee)
                .authorizedBy(username)
                .reason(request.getReason().trim())
                .status("ACTIVE")
                .startsAt(now)
                .createdAt(now)
                .build());

        actionLogRepository.save(WorkflowTaskActionLog.builder()
                .processInstanceId(link.getProcessInstanceId())
                .taskId(taskId)
                .taskDefinitionKey(task.getTaskDefinitionKey())
                .taskName(task.getName())
                .actionType("REASSIGN")
                .performedBy(username)
                .performedRole(truncatePerformedRole(normalizedRoles))
                .comment("Reasignada de " + (previousAssignee != null ? previousAssignee : "SIN_ASIGNAR")
                        + " a " + newAssignee + ": " + request.getReason().trim())
                .idempotencyKey(taskId + ":REASSIGN:" + saved.getId())
                .createdAt(now)
                .build());

        saveNotificationIfAbsent(WorkflowNotification.builder()
                .applicationCode(link.getApplicationCode())
                .processInstanceId(link.getProcessInstanceId())
                .taskId(taskId)
                .recipientUser(newAssignee)
                .costCenterCode(link.getCostCenterCode())
                .eventType("TASK_REASSIGNED")
                .dedupKey(link.getProcessInstanceId() + ":" + taskId + ":TASK_REASSIGNED:" + saved.getId())
                .title("Tarea reasignada: " + task.getName())
                .message("El administrador " + username + " reasignó la tarea '" + task.getName() + "' (folio " + link.getBusinessKey() + "). Motivo: " + request.getReason().trim())
                .readFlag(false)
                .createdAt(now)
                .build());

        return toDelegationDTO(saved);
    }

    @Override
    @Transactional
    public WorkflowTaskDelegationDTO revokeDelegation(String taskId,
                                                      RevokeDelegationRequest request,
                                                      String username,
                                                      Set<String> roles) {
        Task task = taskService.createTaskQuery().taskId(taskId).singleResult();
        if (task == null) {
            throw new BusinessException("No se puede revocar la delegación porque la tarea ya fue completada o no está activa: " + taskId);
        }

        WorkflowInstanceLink link = instanceLinkRepository.findByProcessInstanceId(task.getProcessInstanceId())
                .orElseThrow(() -> new ResourceNotFoundException("Instancia asociada no encontrada"));
        WorkflowAppRegistry app = validateApplication(link.getApplicationCode());
        authorizationService.assertCanAccessApplication(app);

        WorkflowTaskDelegation active = delegationRepository.findFirstByTaskIdAndStatusOrderByCreatedAtDesc(taskId, "ACTIVE")
                .orElseThrow(() -> new ResourceNotFoundException("No existe una delegación activa para la tarea " + taskId));

        Set<String> normalizedRoles = normalizeAuthorities(roles, null);
        boolean isAdmin = normalizedRoles.contains("ROLE_WORKFLOW_ADMIN") || normalizedRoles.contains("WORKFLOW_ADMIN");
        boolean isOwnerOrAuthorizer = username != null
                && (username.equalsIgnoreCase(active.getOriginalOwner()) || username.equalsIgnoreCase(active.getAuthorizedBy()));
        if (!isAdmin && !isOwnerOrAuthorizer) {
            throw new AccessDeniedException("El usuario " + username + " no está autorizado para revocar esta delegación");
        }

        LocalDateTime now = LocalDateTime.now();
        active.setStatus("REVOKED");
        active.setRevokedBy(username);
        active.setRevokedAt(now);
        active.setRevocationReason(request.getReason().trim());
        delegationRepository.save(active);

        taskService.setAssignee(taskId, active.getOriginalOwner());
        taskService.setOwner(taskId, null);

        actionLogRepository.save(WorkflowTaskActionLog.builder()
                .processInstanceId(link.getProcessInstanceId())
                .taskId(taskId)
                .taskDefinitionKey(task.getTaskDefinitionKey())
                .taskName(task.getName())
                .actionType("REVOKE_DELEGATION")
                .performedBy(username)
                .performedRole(truncatePerformedRole(normalizedRoles))
                .comment("Delegación a " + active.getDelegatedTo() + " revocada: " + request.getReason().trim())
                .idempotencyKey(taskId + ":REVOKE:" + active.getId())
                .createdAt(now)
                .build());

        return toDelegationDTO(active);
    }

    @Override
    @Transactional(readOnly = true)
    public List<WorkflowTaskDelegationDTO> getTaskDelegations(String taskId) {
        return delegationRepository.findByTaskIdOrderByCreatedAtDesc(taskId).stream()
                .map(this::toDelegationDTO)
                .toList();
    }

    private WorkflowTaskDelegation enforceDelegationExpirationIfNeeded(Task task) {
        if (task == null) {
            return null;
        }
        WorkflowTaskDelegation active = delegationRepository
                .findFirstByTaskIdAndStatusOrderByCreatedAtDesc(task.getId(), "ACTIVE")
                .orElse(null);
        if (active != null && active.getExpiresAt() != null && active.getExpiresAt().isBefore(LocalDateTime.now())) {
            TransactionTemplate txNew = new TransactionTemplate(transactionManager);
            txNew.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            WorkflowTaskDelegation expired = txNew.execute(status -> {
                WorkflowTaskDelegation managed = delegationRepository.findById(active.getId()).orElse(active);
                managed.setStatus("EXPIRED");
                delegationRepository.saveAndFlush(managed);
                taskService.setAssignee(task.getId(), managed.getOriginalOwner());
                taskService.setOwner(task.getId(), null);
                return managed;
            });
            return expired;
        }
        return active;
    }

    private WorkflowTaskDelegationDTO toDelegationDTO(WorkflowTaskDelegation d) {
        return WorkflowTaskDelegationDTO.builder()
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
                .revokedBy(d.getRevokedBy())
                .revokedAt(d.getRevokedAt())
                .revocationReason(d.getRevocationReason())
                .createdAt(d.getCreatedAt())
                .build();
    }
}
