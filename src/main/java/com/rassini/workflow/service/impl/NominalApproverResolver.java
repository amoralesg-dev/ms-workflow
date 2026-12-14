package com.rassini.workflow.service.impl;

import com.rassini.workflow.entity.WorkflowInstanceLink;
import lombok.extern.slf4j.Slf4j;
import org.flowable.task.api.Task;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Optional;

/**
 * Mecanismo genérico de resolución de aprobador nominal para S02-10.
 * Orden de resolución (sin reglas específicas de ninguna aplicación):
 * 1. task.getAssignee() si la tarea ya tiene titular nominal asignado.
 * 2. Mapa genérico de proceso `approverByTaskKey[taskDefinitionKey]`.
 * 3. Variable genérica de proceso `nominalApprover`.
 * 4. Variable `costCenterApprover` cuando la instancia tiene `costCenterCode` definido.
 * Si ninguno existe (tarea exclusivamente de candidateGroups), devuelve Optional.empty()
 * para conservar la asignación ordinaria del grupo sin redirecciones indiscriminadas.
 */
@Slf4j
@Component
public class NominalApproverResolver {

    public Optional<String> resolveNominalApprover(WorkflowInstanceLink link, Task task, Map<String, Object> processVars) {
        if (task != null && task.getAssignee() != null && !task.getAssignee().isBlank()) {
            return Optional.of(task.getAssignee().trim());
        }
        if (processVars == null || processVars.isEmpty()) {
            log.debug("Tarea {} sin variables de titular nominal; se conserva asignación ordinaria de candidateGroups.",
                    task != null ? task.getId() : "N/A");
            return Optional.empty();
        }

        Object byKeyObj = processVars.get("approverByTaskKey");
        if (task != null && byKeyObj instanceof Map<?, ?> map) {
            Object val = map.get(task.getTaskDefinitionKey());
            if (val != null && !String.valueOf(val).isBlank()) {
                return Optional.of(String.valueOf(val).trim());
            }
        }

        Object nominal = processVars.get("nominalApprover");
        if (nominal != null && !String.valueOf(nominal).isBlank()) {
            return Optional.of(String.valueOf(nominal).trim());
        }

        if (link != null && link.getCostCenterCode() != null && !link.getCostCenterCode().isBlank()) {
            Object ccApprover = processVars.get("costCenterApprover");
            if (ccApprover != null && !String.valueOf(ccApprover).isBlank()) {
                return Optional.of(String.valueOf(ccApprover).trim());
            }
        }

        log.debug("Tarea {} ({}) sin titular nominal resuelto; se mantiene asignación de candidateGroups.",
                task != null ? task.getId() : "N/A",
                task != null ? task.getTaskDefinitionKey() : "N/A");
        return Optional.empty();
    }
}
