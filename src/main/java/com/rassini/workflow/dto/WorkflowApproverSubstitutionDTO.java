package com.rassini.workflow.dto;

import lombok.*;

import java.time.LocalDateTime;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class WorkflowApproverSubstitutionDTO {

    private Long id;
    private String titularUsername;
    private String substituteUsername;
    private String applicationCode;
    private String processDefinitionKey;
    private String reason;
    private boolean includePendingTasks;
    private String status;
    private LocalDateTime startsAt;
    private LocalDateTime endsAt;
    private String cancelledBy;
    private LocalDateTime cancelledAt;
    private String cancellationReason;
    private LocalDateTime createdAt;
}
