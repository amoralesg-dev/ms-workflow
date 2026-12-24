package com.rassini.workflow.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class StartWorkflowInstanceRequest {

    @NotBlank(message = "applicationCode es obligatorio")
    private String applicationCode;

    @NotBlank(message = "processDefinitionKey es obligatorio")
    private String processDefinitionKey;

    @NotBlank(message = "businessKey es obligatorio")
    private String businessKey;

    @NotBlank(message = "businessEntityType es obligatorio")
    private String businessEntityType;

    @NotBlank(message = "businessEntityId es obligatorio")
    private String businessEntityId;

    private String idempotencyKey;

    private String costCenterCode;

    private String requestedBy;

    private Map<String, Object> variables;
}
