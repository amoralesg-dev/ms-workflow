package com.rassini.workflow.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.*;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CancelSubstitutionRequest {

    @NotBlank(message = "El motivo de cancelación es obligatorio")
    @Size(max = 500)
    private String reason;
}
