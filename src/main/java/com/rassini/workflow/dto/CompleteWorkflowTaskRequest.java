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
public class CompleteWorkflowTaskRequest {

    @NotBlank(message = "action es obligatorio (APPROVE, REJECT, RETURN, COMPLETE)")
    private String action;

    private String comment;

    private String idempotencyKey;

    private Map<String, Object> variables;
}
