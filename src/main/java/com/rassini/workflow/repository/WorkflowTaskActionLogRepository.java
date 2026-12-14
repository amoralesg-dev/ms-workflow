package com.rassini.workflow.repository;

import com.rassini.workflow.entity.WorkflowTaskActionLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface WorkflowTaskActionLogRepository extends JpaRepository<WorkflowTaskActionLog, Long> {
    List<WorkflowTaskActionLog> findByProcessInstanceIdOrderByCreatedAtAsc(String processInstanceId);
    List<WorkflowTaskActionLog> findByPerformedByOrderByCreatedAtDesc(String performedBy);
    Optional<WorkflowTaskActionLog> findByIdempotencyKey(String idempotencyKey);
}
