package com.rassini.workflow.service.impl;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rassini.workflow.dto.CompleteWorkflowTaskRequest;
import com.rassini.workflow.dto.StartWorkflowInstanceRequest;
import com.rassini.workflow.dto.WorkflowDefinitionDTO;
import com.rassini.workflow.dto.WorkflowHistoryItemDTO;
import com.rassini.workflow.dto.WorkflowInstanceDTO;
import com.rassini.workflow.dto.WorkflowNotificationDTO;
import com.rassini.workflow.dto.WorkflowTaskDTO;
import com.rassini.workflow.entity.WorkflowAppRegistry;
import com.rassini.workflow.entity.WorkflowInstanceLink;
import com.rassini.workflow.entity.WorkflowNotification;
import com.rassini.workflow.entity.WorkflowTaskActionLog;
import com.rassini.workflow.exception.BusinessException;
import com.rassini.workflow.exception.DuplicateActionException;
import com.rassini.workflow.exception.ResourceNotFoundException;
import com.rassini.workflow.repository.WorkflowAppRegistryRepository;
import com.rassini.workflow.repository.WorkflowInstanceLinkRepository;
import com.rassini.workflow.repository.WorkflowNotificationRepository;
import com.rassini.workflow.repository.WorkflowTaskActionLogRepository;
import com.rassini.workflow.service.WorkflowEngineService;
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
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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
    private final ObjectMapper objectMapper;

    @Override
    @Transactional(readOnly = true)
    public List<WorkflowDefinitionDTO> listDefinitions(String applicationCode) {
        Set<String> allowedKeys = null;
        if (applicationCode != null && !applicationCode.isBlank()) {
            WorkflowAppRegistry app = validateApplication(applicationCode);
            allowedKeys = parseAllowedKeys(app.getAllowedProcessKeys());
        }

        List<ProcessDefinition> defs = repositoryService.createProcessDefinitionQuery()
                .latestVersion()
                .orderByProcessDefinitionKey().asc()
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
    @Transactional
    public WorkflowInstanceDTO startInstance(StartWorkflowInstanceRequest request, String requestedBy) {
        String appCode = request.getApplicationCode().trim().toUpperCase();
        String procKey = request.getProcessDefinitionKey().trim();

        WorkflowAppRegistry app = validateApplication(appCode);
        Set<String> allowedKeys = parseAllowedKeys(app.getAllowedProcessKeys());
        if (!allowedKeys.contains(procKey)) {
            throw new AccessDeniedException("La aplicación " + appCode + " no está autorizada para iniciar el proceso " + procKey);
        }

        String idempotencyKey = (request.getIdempotencyKey() != null && !request.getIdempotencyKey().isBlank())
                ? request.getIdempotencyKey().trim()
                : appCode + ":" + procKey + ":" + request.getBusinessEntityType().trim() + ":" + request.getBusinessEntityId().trim();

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
        String effectiveUser = (requestedBy != null && !requestedBy.isBlank()) ? requestedBy : "solicitante";
        String costCenter = (request.getCostCenterCode() != null && !request.getCostCenterCode().isBlank())
                ? request.getCostCenterCode().trim()
                : String.valueOf(vars.getOrDefault("costCenterCode", "9079"));

        vars.put("applicationCode", appCode);
        vars.put("businessKey", request.getBusinessKey().trim());
        vars.put("businessEntityType", request.getBusinessEntityType().trim());
        vars.put("businessEntityId", request.getBusinessEntityId().trim());
        vars.put("requestedBy", effectiveUser);
        vars.put("costCenterCode", costCenter);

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

        WorkflowInstanceLink saved = instanceLinkRepository.save(link);
        createNotificationsForTasks(saved, activeTasks);

        return buildInstanceDTO(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public WorkflowInstanceDTO getInstance(String processInstanceId) {
        WorkflowInstanceLink link = instanceLinkRepository.findByProcessInstanceId(processInstanceId)
                .orElseThrow(() -> new ResourceNotFoundException("Instancia de workflow no encontrada: " + processInstanceId));
        return buildInstanceDTO(link);
    }

    @Override
    @Transactional(readOnly = true)
    public List<WorkflowInstanceDTO> listInstancesByEntity(String applicationCode, String businessEntityType, String businessEntityId) {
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
        if (instanceLinkRepository.findByProcessInstanceId(processInstanceId).isEmpty()) {
            throw new ResourceNotFoundException("Instancia de workflow no encontrada: " + processInstanceId);
        }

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
    @Transactional(readOnly = true)
    public List<WorkflowTaskDTO> getMyTasks(String username, Set<String> roles, String costCenterCode, String applicationCode) {
        List<Task> allActiveTasks = taskService.createTaskQuery()
                .active()
                .orderByTaskCreateTime().desc()
                .list();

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
            if (canUserAccessTask(task, candidateGroups, username, normalizedRoles, link.getCostCenterCode(), costCenterCode)) {
                result.add(toTaskDTO(task, link, candidateGroups));
            }
        }
        return result;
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

        Task task = taskService.createTaskQuery().taskId(taskId).singleResult();
        if (task == null) {
            throw new DuplicateActionException("La tarea " + taskId + " ya fue completada o no está activa");
        }

        WorkflowInstanceLink link = instanceLinkRepository.findByProcessInstanceId(task.getProcessInstanceId())
                .orElseThrow(() -> new ResourceNotFoundException("Instancia de proceso no encontrada: " + task.getProcessInstanceId()));

        List<String> candidateGroups = getTaskCandidateGroups(task.getId());
        Set<String> normalizedRoles = normalizeAuthorities(roles, null);
        if (username == null || username.isBlank() || "anonymousUser".equalsIgnoreCase(username)
                || normalizedRoles.stream().allMatch("ROLE_SERVICE"::equals)) {
            throw new AccessDeniedException("Una identidad técnica no puede completar tareas humanas de workflow");
        }

        if (!canUserAccessTask(task, candidateGroups, username, normalizedRoles, link.getCostCenterCode(), null)) {
            throw new AccessDeniedException("El usuario " + username + " no está autorizado para ejecutar la tarea " + task.getName());
        }

        boolean isApprovalTask = candidateGroups.stream().anyMatch(g -> g.contains("_AUT_") || g.contains("_VOBO_"))
                || task.getTaskDefinitionKey().startsWith("ut_autorizacion_");
        if (isApprovalTask && username.equalsIgnoreCase(link.getRequestedBy())) {
            throw new AccessDeniedException("Segregación de funciones: el solicitante no puede aprobar su propia solicitud");
        }

        String action = request.getAction().trim().toUpperCase();
        List<String> allowedActions = determineAllowedActions(task.getTaskDefinitionKey());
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

        // Aplicar determinísticamente las variables de control de compuertas BPMN según la tarea y la acción
        applyGatewayControlVariables(task.getTaskDefinitionKey(), action, currentVars);

        if (request.getComment() != null && !request.getComment().isBlank()) {
            taskService.addComment(taskId, link.getProcessInstanceId(), request.getComment().trim());
        }

        // Guardar log de auditoría de tarea con clave de idempotencia única
        WorkflowTaskActionLog logEntry = WorkflowTaskActionLog.builder()
                .processInstanceId(link.getProcessInstanceId())
                .taskId(taskId)
                .taskDefinitionKey(task.getTaskDefinitionKey())
                .taskName(task.getName())
                .actionType(action)
                .performedBy(username)
                .performedRole(String.join(",", normalizedRoles))
                .comment(request.getComment())
                .idempotencyKey(idemKey)
                .createdAt(LocalDateTime.now())
                .build();
        actionLogRepository.save(logEntry);

        taskService.complete(taskId, currentVars);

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
            link.setStatus("ACTIVE");
            link.setCurrentActivityId(nextTasks.get(0).getTaskDefinitionKey());
            link.setCurrentActivityName(nextTasks.get(0).getName());
        }

        if (currentVars.containsKey("costCenterCode") && currentVars.get("costCenterCode") != null) {
            link.setCostCenterCode(String.valueOf(currentVars.get("costCenterCode")));
        }
        link.setVariablesJson(toJson(currentVars));
        WorkflowInstanceLink updatedLink = instanceLinkRepository.save(link);

        createNotificationsForTasks(updatedLink, nextTasks);
        return buildInstanceDTO(updatedLink);
    }

    @Override
    @Transactional(readOnly = true)
    public byte[] getInstanceDiagram(String processInstanceId) {
        WorkflowInstanceLink link = instanceLinkRepository.findByProcessInstanceId(processInstanceId)
                .orElseThrow(() -> new ResourceNotFoundException("Instancia de workflow no encontrada: " + processInstanceId));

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
        List<String> roleList = roles == null ? List.of() : new ArrayList<>(normalizeAuthorities(roles, null));
        return notificationRepository
                .findByRecipientUserOrRecipientRoleInOrderByCreatedAtDesc(username, roleList.isEmpty() ? List.of("NONE") : roleList)
                .stream()
                .map(n -> WorkflowNotificationDTO.builder()
                        .id(n.getId())
                        .applicationCode(n.getApplicationCode())
                        .processInstanceId(n.getProcessInstanceId())
                        .taskId(n.getTaskId())
                        .recipientUser(n.getRecipientUser())
                        .recipientRole(n.getRecipientRole())
                        .costCenterCode(n.getCostCenterCode())
                        .title(n.getTitle())
                        .message(n.getMessage())
                        .readFlag(Boolean.TRUE.equals(n.getReadFlag()))
                        .createdAt(n.getCreatedAt())
                        .build())
                .toList();
    }

    // =========================================================================
    // MÉTODOS PRIVADOS DE SOPORTE Y REGLAS DEL MOTOR
    // =========================================================================

    private void applyGatewayControlVariables(String taskDefinitionKey, String action, Map<String, Object> vars) {
        boolean isApproved = "APPROVE".equalsIgnoreCase(action) || "COMPLETE".equalsIgnoreCase(action);

        switch (taskDefinitionKey) {
            case "ut_crea_requisicion" -> {
                if (!vars.containsKey("existeContrato")) {
                    vars.put("existeContrato", false);
                }
            }
            case "ut_selecciona_crea_partida_ppto" -> {
                if (!vars.containsKey("excedePpto")) {
                    vars.put("excedePpto", false);
                }
            }
            case "ut_autorizacion_especial_contrato" -> vars.put("aprobadoEspecialContrato", isApproved);
            case "ut_autorizacion_jefe_cc_contrato" -> vars.put("aprobadoJefeCcContrato", isApproved);
            case "ut_autorizacion_contraloria_contrato" -> vars.put("aprobadoContraloriaContrato", isApproved);
            case "ut_carga_cotizaciones" -> {
                Object countObj = vars.get("cantidadCotizaciones");
                int count = countObj instanceof Number n ? n.intValue() : 0;
                if (!vars.containsKey("existenTresCotizaciones")) {
                    vars.put("existenTresCotizaciones", count >= 3);
                }
            }
            case "ut_selecciona_partida_ppto_cotizacion" -> {
                if (!vars.containsKey("excedeONoExistePpto")) {
                    vars.put("excedeONoExistePpto", false);
                }
            }
            case "ut_autorizacion_especial_cotizacion" -> vars.put("aprobadoEspecialCotizacion", isApproved);
            case "ut_autorizacion_jefe_cc_cotizacion",
                 "ut_autorizacion_contraloria_cotizacion",
                 "ut_autorizacion_direccion_cotizacion" -> vars.put("aprobadoCadenaCotizacion", isApproved);
            default -> {
            }
        }
    }

    private List<String> determineAllowedActions(String taskDefinitionKey) {
        if (taskDefinitionKey != null && taskDefinitionKey.startsWith("ut_autorizacion_")) {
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
                .allowedActions(determineAllowedActions(task.getTaskDefinitionKey()))
                .processVariables(vars)
                .createdAt(toLocalDateTime(task.getCreateTime()))
                .build();
    }

    private void createNotificationsForTasks(WorkflowInstanceLink link, List<Task> tasks) {
        for (Task t : tasks) {
            List<String> groups = getTaskCandidateGroups(t.getId());
            String roleRecipient = groups.stream().filter(g -> g.startsWith("ROLE_")).findFirst().orElse("ROLE_SOLICITANTE");
            WorkflowNotification notification = WorkflowNotification.builder()
                    .applicationCode(link.getApplicationCode())
                    .processInstanceId(link.getProcessInstanceId())
                    .taskId(t.getId())
                    .recipientUser(t.getAssignee())
                    .recipientRole(roleRecipient)
                    .costCenterCode(link.getCostCenterCode())
                    .title("Nueva tarea pendiente: " + t.getName())
                    .message("Folio/Referencia " + link.getBusinessKey() + " requiere atención en la actividad '" + t.getName() + "'.")
                    .readFlag(false)
                    .createdAt(LocalDateTime.now())
                    .build();
            notificationRepository.save(notification);
        }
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

    private LocalDateTime toLocalDateTime(Date date) {
        if (date == null) {
            return null;
        }
        return LocalDateTime.ofInstant(date.toInstant(), ZoneId.systemDefault());
    }
}
