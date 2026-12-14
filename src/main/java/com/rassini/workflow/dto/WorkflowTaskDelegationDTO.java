package com.rassini.workflow.dto;

import lombok.*;

import java.time.LocalDateTime;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class WorkflowTaskDelegationDTO {

    private Long id;
    private String taskId;
    private String processInstanceId;
    private String processDefinitionKey;
    private String applicationCode;
    private String delegationType;
    private String originalOwner;
    private String delegatedTo;
    private String authorizedBy;
    private String reason;
    private String status;
    private LocalDateTime startsAt;
    private LocalDateTime expiresAt;
    private String revokedBy;
    private LocalDateTime revokedAt;
    private String revocationReason;
    private LocalDateTime createdAt;
}
