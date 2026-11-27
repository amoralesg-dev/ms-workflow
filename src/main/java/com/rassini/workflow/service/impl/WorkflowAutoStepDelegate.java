package com.rassini.workflow.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.flowable.engine.delegate.DelegateExecution;
import org.flowable.engine.delegate.JavaDelegate;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * Delegado genérico de tareas automáticas (ServiceTask) en Flowable BPMN 2.0.
 * Registra trazabilidad de la ejecución automática en las variables del proceso sin
 * acoplarse a entidades específicas de ninguna aplicación de negocio.
 */
@Slf4j
@Component("workflowAutoStepDelegate")
public class WorkflowAutoStepDelegate implements JavaDelegate {

    @Override
    public void execute(DelegateExecution execution) {
        String activityId = execution.getCurrentActivityId();
        String processInstanceId = execution.getProcessInstanceId();
        log.info("[MS-WORKFLOW][AUTO-STEP] Ejecutando ServiceTask '{}' en instancia '{}'", activityId, processInstanceId);

        execution.setVariable("lastAutoStepId", activityId);
        execution.setVariable("lastAutoStepExecutedAt", LocalDateTime.now().toString());
    }
}
