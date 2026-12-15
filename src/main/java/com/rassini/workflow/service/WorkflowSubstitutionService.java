package com.rassini.workflow.service;

import com.rassini.workflow.dto.CancelSubstitutionRequest;
import com.rassini.workflow.dto.CreateSubstitutionRequest;
import com.rassini.workflow.dto.WorkflowApproverSubstitutionDTO;
import com.rassini.workflow.dto.WorkflowTaskDelegationDTO;
import com.rassini.workflow.entity.WorkflowInstanceLink;
import org.flowable.task.api.Task;

import java.util.List;

public interface WorkflowSubstitutionService {

    WorkflowApproverSubstitutionDTO createSubstitution(CreateSubstitutionRequest request, String titularUsername);

    List<WorkflowApproverSubstitutionDTO> getMySubstitutions(String titularUsername);

    WorkflowApproverSubstitutionDTO getMyActiveSubstitution(String titularUsername, String applicationCode, String processDefinitionKey);

    WorkflowApproverSubstitutionDTO cancelSubstitution(Long id, CancelSubstitutionRequest request, String requesterUsername);

    List<WorkflowTaskDelegationDTO> getTasksReceivedBySubstitution(String substituteUsername);

    void applyActiveSubstitutionsToTasks(WorkflowInstanceLink link, List<Task> tasks);

    int processExpiredSubstitutionsAndDelegations();
}
