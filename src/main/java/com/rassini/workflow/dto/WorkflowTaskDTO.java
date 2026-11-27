package com.rassini.workflow.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WorkflowTaskDTO {
    private String taskId;
    private String processInstanceId;
    private String processDefinitionKey;
    private String applicationCode;
    private String businessKey;
    private String businessEntityType;
    private String businessEntityId;
    private String taskDefinitionKey;
    private String name;
    private String description;
    private String assignee;
    private List<String> candidateGroups;
    private String costCenterCode;
    private List<String> allowedActions;
    private Map<String, Object> processVariables;
    private LocalDateTime createdAt;
}
