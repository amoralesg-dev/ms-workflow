package com.rassini.workflow.repository;

import com.rassini.workflow.entity.WorkflowNotificationTemplate;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface WorkflowNotificationTemplateRepository extends JpaRepository<WorkflowNotificationTemplate, Long> {

    Optional<WorkflowNotificationTemplate> findFirstByTemplateCodeAndApplicationCodeAndChannelAndActiveTrue(
            String templateCode, String applicationCode, String channel);

    Optional<WorkflowNotificationTemplate> findFirstByTemplateCodeAndApplicationCodeIsNullAndChannelAndActiveTrue(
            String templateCode, String channel);

    List<WorkflowNotificationTemplate> findByApplicationCodeOrderByTemplateCodeAsc(String applicationCode);
}
