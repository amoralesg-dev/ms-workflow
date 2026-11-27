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
public class WorkflowInstanceDTO {
    private Long linkId;
    private String applicationCode;
    private String processDefinitionKey;
    private Integer processDefinitionVersion;
    private String businessKey;
    private String businessEntityType;
    private String businessEntityId;
    private String processInstanceId;
    private String requestedBy;
    private String costCenterCode;
    private String status;
    private String currentActivityId;
    private String currentActivityName;
    private Map<String, Object> variables;
    private List<WorkflowTaskDTO> activeTasks;
    private LocalDateTime createdAt;
    private LocalDateTime completedAt;
}
