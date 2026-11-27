package com.rassini.workflow.service;

import com.rassini.workflow.dto.CompleteWorkflowTaskRequest;
import com.rassini.workflow.dto.StartWorkflowInstanceRequest;
import com.rassini.workflow.dto.WorkflowDefinitionDTO;
import com.rassini.workflow.dto.WorkflowHistoryItemDTO;
import com.rassini.workflow.dto.WorkflowInstanceDTO;
import com.rassini.workflow.dto.WorkflowNotificationDTO;
import com.rassini.workflow.dto.WorkflowTaskDTO;

import java.util.List;
import java.util.Set;

public interface WorkflowEngineService {

    List<WorkflowDefinitionDTO> listDefinitions(String applicationCode);

    WorkflowInstanceDTO startInstance(StartWorkflowInstanceRequest request, String requestedBy);

    WorkflowInstanceDTO getInstance(String processInstanceId);

    List<WorkflowInstanceDTO> listInstancesByEntity(String applicationCode, String businessEntityType, String businessEntityId);

    List<WorkflowHistoryItemDTO> getInstanceHistory(String processInstanceId);

    List<WorkflowTaskDTO> getMyTasks(String username, Set<String> roles, String costCenterCode, String applicationCode);

    WorkflowTaskDTO getTaskDetail(String taskId);

    WorkflowTaskDTO claimTask(String taskId, String username, Set<String> roles);

    WorkflowInstanceDTO completeTask(String taskId, CompleteWorkflowTaskRequest request, String username, Set<String> roles);

    byte[] getInstanceDiagram(String processInstanceId);

    String getInstanceBpmnXml(String processInstanceId);

    List<WorkflowNotificationDTO> getMyNotifications(String username, Set<String> roles);
}
