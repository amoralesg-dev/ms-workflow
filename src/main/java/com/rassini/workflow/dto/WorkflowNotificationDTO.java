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
public class WorkflowNotificationDTO {
    private Long id;
    private String applicationCode;
    private String processInstanceId;
    private String taskId;
    private String recipientUser;
    private String recipientRole;
    private String costCenterCode;
    private String title;
    private String message;
    private String eventType;
    private boolean readFlag;
    private LocalDateTime readAt;
    private LocalDateTime createdAt;
}
