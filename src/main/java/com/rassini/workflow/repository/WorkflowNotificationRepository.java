package com.rassini.workflow.repository;

import com.rassini.workflow.entity.WorkflowNotification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface WorkflowNotificationRepository extends JpaRepository<WorkflowNotification, Long> {
    List<WorkflowNotification> findByRecipientUserOrRecipientRoleInOrderByCreatedAtDesc(String recipientUser, List<String> roles);
    List<WorkflowNotification> findByProcessInstanceIdOrderByCreatedAtDesc(String processInstanceId);
    boolean existsByDedupKey(String dedupKey);
}
