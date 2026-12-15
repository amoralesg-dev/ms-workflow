package com.rassini.workflow.repository;

import com.rassini.workflow.entity.WorkflowNotificationOutbox;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface WorkflowNotificationOutboxRepository extends JpaRepository<WorkflowNotificationOutbox, Long> {

    Optional<WorkflowNotificationOutbox> findByDedupKey(String dedupKey);

    List<WorkflowNotificationOutbox> findByStatusInAndNextRetryAtLessThanEqualOrderByCreatedAtAsc(
            Collection<String> statuses, LocalDateTime now);

    List<WorkflowNotificationOutbox> findByStatusOrderByCreatedAtAsc(String status);

    List<WorkflowNotificationOutbox> findByApplicationCodeOrderByCreatedAtDesc(String applicationCode);
}
