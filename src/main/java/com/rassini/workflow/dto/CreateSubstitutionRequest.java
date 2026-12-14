package com.rassini.workflow.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.*;

import java.time.LocalDateTime;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CreateSubstitutionRequest {

    @NotBlank(message = "El usuario sustituto es obligatorio")
    @Size(max = 100)
    private String substituteUsername;

    @NotNull(message = "La fecha de inicio es obligatoria")
    private LocalDateTime startsAt;

    @NotNull(message = "La fecha de fin es obligatoria")
    private LocalDateTime endsAt;

    @NotBlank(message = "El motivo de ausencia es obligatorio")
    @Size(max = 500)
    private String reason;

    @Size(max = 64)
    private String applicationCode;

    @Size(max = 128)
    private String processDefinitionKey;

    private boolean includePendingTasks;
}
