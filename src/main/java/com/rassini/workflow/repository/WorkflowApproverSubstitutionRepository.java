package com.rassini.workflow.repository;

import com.rassini.workflow.entity.WorkflowApproverSubstitution;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

public interface WorkflowApproverSubstitutionRepository extends JpaRepository<WorkflowApproverSubstitution, Long> {

    List<WorkflowApproverSubstitution> findByTitularUsernameOrderByCreatedAtDesc(String titularUsername);

    List<WorkflowApproverSubstitution> findByTitularUsernameAndStatusIn(String titularUsername, Collection<String> statuses);

    List<WorkflowApproverSubstitution> findBySubstituteUsernameAndStatusIn(String substituteUsername, Collection<String> statuses);

    List<WorkflowApproverSubstitution> findByStatusInAndEndsAtLessThanEqual(Collection<String> statuses, LocalDateTime now);
}
