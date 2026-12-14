package com.rassini.workflow.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WorkflowTaskSummaryDTO {
    private long totalPendingTasks;
    private long unreadNotifications;
    private List<ApplicationSummaryDTO> byApplication;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ApplicationSummaryDTO {
        private String applicationCode;
        private long pendingTasks;
        private long unreadNotifications;
    }
}
