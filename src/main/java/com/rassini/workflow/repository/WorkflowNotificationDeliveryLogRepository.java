package com.rassini.workflow.repository;

import com.rassini.workflow.entity.WorkflowNotificationDeliveryLog;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface WorkflowNotificationDeliveryLogRepository extends JpaRepository<WorkflowNotificationDeliveryLog, Long> {

    List<WorkflowNotificationDeliveryLog> findByOutboxIdOrderByAttemptNumberAsc(Long outboxId);
}
