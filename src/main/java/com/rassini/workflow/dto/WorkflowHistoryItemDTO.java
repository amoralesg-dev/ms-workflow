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
public class WorkflowHistoryItemDTO {
    private String activityId;
    private String activityName;
    private String activityType;
    private String taskId;
    private String assignee;
    private String actionType;
    private String performedBy;
    private String performedRole;
    private String comment;
    private LocalDateTime startTime;
    private LocalDateTime endTime;
    private Long durationInMillis;
}
