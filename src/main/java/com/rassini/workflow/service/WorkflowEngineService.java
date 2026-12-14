package com.rassini.workflow.service;

import com.rassini.workflow.dto.CompleteWorkflowTaskRequest;
import com.rassini.workflow.dto.DelegateWorkflowTaskRequest;
import com.rassini.workflow.dto.ReassignWorkflowTaskRequest;
import com.rassini.workflow.dto.RevokeDelegationRequest;
import com.rassini.workflow.dto.StartWorkflowInstanceRequest;
import com.rassini.workflow.dto.WorkflowDefinitionDTO;
import com.rassini.workflow.dto.WorkflowHistoryItemDTO;
import com.rassini.workflow.dto.WorkflowInstanceDTO;
import com.rassini.workflow.dto.WorkflowNotificationDTO;
import com.rassini.workflow.dto.WorkflowTaskDTO;
import com.rassini.workflow.dto.WorkflowTaskDelegationDTO;
import com.rassini.workflow.dto.WorkflowTaskSummaryDTO;

import java.util.List;
import java.util.Set;

public interface WorkflowEngineService {

    List<WorkflowDefinitionDTO> listDefinitions(String applicationCode);

    List<WorkflowDefinitionDTO> listDefinitions(String applicationCode, boolean allVersions);

    WorkflowInstanceDTO startInstance(StartWorkflowInstanceRequest request, String requestedBy);

    WorkflowInstanceDTO getInstance(String processInstanceId);

    List<WorkflowInstanceDTO> listInstancesByEntity(String applicationCode, String businessEntityType, String businessEntityId);

    List<WorkflowHistoryItemDTO> getInstanceHistory(String processInstanceId);

    List<WorkflowTaskDTO> getMyTasks(String username, Set<String> roles, String costCenterCode, String applicationCode);

    List<WorkflowTaskDTO> getMyTasks(String username, Set<String> roles, String costCenterCode, String applicationCode,
                                     Integer page, Integer size, String sort);

    WorkflowTaskSummaryDTO getMyTasksSummary(String username, Set<String> roles, String costCenterCode);

    WorkflowTaskDTO getTaskDetail(String taskId);

    WorkflowTaskDTO claimTask(String taskId, String username, Set<String> roles);

    WorkflowInstanceDTO completeTask(String taskId, CompleteWorkflowTaskRequest request, String username, Set<String> roles);

    byte[] getInstanceDiagram(String processInstanceId);

    String getInstanceBpmnXml(String processInstanceId);

    List<WorkflowNotificationDTO> getMyNotifications(String username, Set<String> roles);

    List<WorkflowNotificationDTO> getMyNotifications(String username, Set<String> roles, boolean unreadOnly,
                                                     String applicationCode, Integer page, Integer size);

    WorkflowNotificationDTO markNotificationAsRead(Long notificationId, String username, Set<String> roles);

    WorkflowTaskDelegationDTO delegateTask(String taskId, DelegateWorkflowTaskRequest request, String username, Set<String> roles);

    WorkflowTaskDelegationDTO reassignTask(String taskId, ReassignWorkflowTaskRequest request, String username, Set<String> roles);

    WorkflowTaskDelegationDTO revokeDelegation(String taskId, RevokeDelegationRequest request, String username, Set<String> roles);

    List<WorkflowTaskDelegationDTO> getTaskDelegations(String taskId);
}
