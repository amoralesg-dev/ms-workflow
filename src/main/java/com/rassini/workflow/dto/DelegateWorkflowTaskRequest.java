package com.rassini.workflow.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.*;

import java.time.LocalDateTime;
import java.util.Set;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DelegateWorkflowTaskRequest {

    @NotBlank(message = "El usuario delegado (delegateUsername) es obligatorio")
    @Size(max = 100)
    private String delegateUsername;

    @NotBlank(message = "El motivo de la delegación es obligatorio")
    @Size(max = 500)
    private String reason;

    private LocalDateTime expiresAt;

    /**
     * Autoridades efectivas del delegado resueltas desde IAM (opcional cuando el puerto IAM las consulta directamente).
     */
    private Set<String> delegateAuthorities;
}
