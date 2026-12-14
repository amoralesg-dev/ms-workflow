package com.rassini.workflow.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.*;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RevokeDelegationRequest {

    @NotBlank(message = "El motivo de revocación es obligatorio")
    @Size(max = 500)
    private String reason;
}
