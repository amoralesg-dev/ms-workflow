package com.rassini.workflow.repository;

import com.rassini.workflow.entity.WorkflowNotificationRule;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface WorkflowNotificationRuleRepository extends JpaRepository<WorkflowNotificationRule, Long> {

    List<WorkflowNotificationRule> findByApplicationCodeAndEventTypeAndEnabledTrue(String applicationCode, String eventType);

    List<WorkflowNotificationRule> findByApplicationCodeOrderByEventTypeAsc(String applicationCode);

    List<WorkflowNotificationRule> findByEventTypeAndEnabledTrue(String eventType);
}
