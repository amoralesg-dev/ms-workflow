package com.rassini.workflow.repository;

import com.rassini.workflow.entity.WorkflowAppRegistry;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface WorkflowAppRegistryRepository extends JpaRepository<WorkflowAppRegistry, Long> {
    Optional<WorkflowAppRegistry> findByApplicationCodeAndActiveTrue(String applicationCode);
    boolean existsByServiceClientIdIgnoreCaseAndActiveTrue(String serviceClientId);
}
