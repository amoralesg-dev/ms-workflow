package com.rassini.workflow.notification;

import lombok.Builder;
import lombok.Value;

import java.util.Collections;
import java.util.Map;

@Value
@Builder
public class WorkflowNotificationDomainEvent {
    String eventId;
    WorkflowNotificationEventType eventType;
    String applicationCode;
    String processDefinitionKey;
    String processInstanceId;
    String taskId;
    String taskDefinitionKey;
    String taskName;
    String businessKey;
    String costCenterCode;
    String actorUsername;
    String recipientUser;
    String recipientRole;
    String recipientEmail;
    String outcome;
    String defaultSubject;
    String defaultBody;
    @Builder.Default
    Map<String, Object> variables = Collections.emptyMap();
}
