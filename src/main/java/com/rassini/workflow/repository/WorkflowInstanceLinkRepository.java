package com.rassini.workflow.repository;

import com.rassini.workflow.entity.WorkflowInstanceLink;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface WorkflowInstanceLinkRepository extends JpaRepository<WorkflowInstanceLink, Long> {
    Optional<WorkflowInstanceLink> findByProcessInstanceId(String processInstanceId);
    Optional<WorkflowInstanceLink> findByIdempotencyKey(String idempotencyKey);
    List<WorkflowInstanceLink> findByApplicationCodeAndBusinessEntityTypeAndBusinessEntityIdOrderByCreatedAtDesc(
            String applicationCode, String businessEntityType, String businessEntityId);
    List<WorkflowInstanceLink> findByApplicationCodeOrderByCreatedAtDesc(String applicationCode);
}
