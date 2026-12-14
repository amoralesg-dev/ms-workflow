package com.rassini.workflow.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.*;

import java.util.Set;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ReassignWorkflowTaskRequest {

    @NotBlank(message = "El nuevo responsable (newAssignee) es obligatorio")
    @Size(max = 100)
    private String newAssignee;

    @NotBlank(message = "El motivo de la reasignación administrativa es obligatorio")
    @Size(max = 500)
    private String reason;

    private Set<String> newAssigneeAuthorities;
}
