package com.rassini.workflow.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WorkflowDefinitionDTO {
    private String id;
    private String processDefinitionKey;
    private String name;
    private int version;
    private String deploymentId;
    private String resourceName;
    private boolean suspended;
    private LocalDateTime deployedAt;
}
