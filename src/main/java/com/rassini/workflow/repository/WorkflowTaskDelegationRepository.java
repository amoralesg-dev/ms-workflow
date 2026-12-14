package com.rassini.workflow.repository;

import com.rassini.workflow.entity.WorkflowTaskDelegation;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface WorkflowTaskDelegationRepository extends JpaRepository<WorkflowTaskDelegation, Long> {

    Optional<WorkflowTaskDelegation> findFirstByTaskIdAndStatusOrderByCreatedAtDesc(String taskId, String status);

    List<WorkflowTaskDelegation> findByTaskIdOrderByCreatedAtDesc(String taskId);

    List<WorkflowTaskDelegation> findByProcessInstanceIdOrderByCreatedAtAsc(String processInstanceId);
}
