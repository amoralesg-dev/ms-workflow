package com.rassini.workflow;

import com.rassini.workflow.dto.*;
import com.rassini.workflow.entity.WorkflowTaskDelegation;
import com.rassini.workflow.exception.BusinessException;
import com.rassini.workflow.repository.WorkflowTaskDelegationRepository;
import com.rassini.workflow.service.WorkflowEngineService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class WorkflowTaskDelegationIntegrationTest {

    @Autowired
    private WorkflowEngineService workflowService;

    @Autowired
    private WorkflowTaskDelegationRepository delegationRepository;

    private static final String APP = "POLIZA_ELECTRONICA";
    private static final String KEY = "DEMO_SOLICITUD_DOS_PASOS";
    private static final String SOL = "s2_solicitante";
    private static final String AUT = "s2_autorizador_cc";
    private static final String SUPLENTE = "s2_suplente_cc";
    private static final Set<String> ROLES_SOL = Set.of("POLIZA_EV_REQUISICION_CREAR", "WORKFLOW_TAREA_COMPLETAR");
    private static final Set<String> ROLES_AUT = Set.of("POLIZA_EV_AUT_JEFE_CC", "WORKFLOW_TAREA_COMPLETAR");
    private static final Set<String> ROLES_ADMIN = Set.of("WORKFLOW_ADMIN", "WORKFLOW_TAREA_COMPLETAR");

    private String startAndAdvanceToAuthorization(String businessKey) {
        StartWorkflowInstanceRequest req = StartWorkflowInstanceRequest.builder()
                .applicationCode(APP)
                .processDefinitionKey(KEY)
                .businessKey(businessKey)
                .businessEntityType("DEMO_DELEGACION")
                .businessEntityId(businessKey)
                .costCenterCode("9079")
                .build();
        WorkflowInstanceDTO inst = workflowService.startInstance(req, SOL);
        CompleteWorkflowTaskRequest c1 = new CompleteWorkflowTaskRequest();
        c1.setAction("COMPLETE");
        WorkflowInstanceDTO atAut = workflowService.completeTask(
                inst.getActiveTasks().get(0).getTaskId(), c1, SOL, ROLES_SOL);
        return atAut.getActiveTasks().get(0).getTaskId();
    }

    @Test
    void delegacionTemporal_suplenteApruebaYConservaTrazabilidad() {
        String taskId = startAndAdvanceToAuthorization("DEL-APPROVE-001");

        DelegateWorkflowTaskRequest delReq = DelegateWorkflowTaskRequest.builder()
                .delegateUsername(SUPLENTE)
                .reason("Vacaciones del titular")
                .expiresAt(LocalDateTime.now().plusHours(4))
                .delegateAuthorities(ROLES_AUT)
                .build();

        WorkflowTaskDelegationDTO del = workflowService.delegateTask(taskId, delReq, AUT, ROLES_AUT);
        assertEquals("ACTIVE", del.getStatus());
        assertEquals("DELEGATION", del.getDelegationType());
        assertEquals(AUT, del.getOriginalOwner());
        assertEquals(SUPLENTE, del.getDelegatedTo());

        CompleteWorkflowTaskRequest approveReq = new CompleteWorkflowTaskRequest();
        approveReq.setAction("APPROVE");
        approveReq.setComment("Aprobado por suplente autorizado");

        WorkflowInstanceDTO finished = workflowService.completeTask(taskId, approveReq, SUPLENTE, ROLES_AUT);
        assertEquals("COMPLETED", finished.getStatus());

        List<WorkflowTaskDelegationDTO> history = workflowService.getTaskDelegations(taskId);
        assertEquals("COMPLETED", history.get(0).getStatus());

        // No permite revocar una tarea ya completada
        assertThrows(BusinessException.class, () ->
                workflowService.revokeDelegation(taskId, RevokeDelegationRequest.builder().reason("Tardía").build(), AUT, ROLES_AUT));
    }

    @Test
    void delegacionRevocada_restauraTitularYBloqueaSuplente() {
        String taskId = startAndAdvanceToAuthorization("DEL-REVOKE-001");

        workflowService.delegateTask(taskId, DelegateWorkflowTaskRequest.builder()
                .delegateUsername(SUPLENTE)
                .reason("Ausencia temporal")
                .delegateAuthorities(ROLES_AUT)
                .build(), AUT, ROLES_AUT);

        WorkflowTaskDelegationDTO revoked = workflowService.revokeDelegation(
                taskId, RevokeDelegationRequest.builder().reason("Titular regresó").build(), AUT, ROLES_AUT);
        assertEquals("REVOKED", revoked.getStatus());

        CompleteWorkflowTaskRequest approveReq = new CompleteWorkflowTaskRequest();
        approveReq.setAction("APPROVE");
        approveReq.setComment("Intento tras revocación");

        // El suplente ya no puede aprobar porque la tarea volvió al titular
        assertThrows(AccessDeniedException.class, () ->
                workflowService.completeTask(taskId, approveReq, SUPLENTE, ROLES_AUT));

        // El titular sí puede aprobar
        WorkflowInstanceDTO finished = workflowService.completeTask(taskId, approveReq, AUT, ROLES_AUT);
        assertEquals("COMPLETED", finished.getStatus());
    }

    @Test
    void delegacionVencida_expiraBajoDemandaYBloqueaSuplente() {
        String taskId = startAndAdvanceToAuthorization("DEL-EXPIRED-001");

        WorkflowTaskDelegationDTO del = workflowService.delegateTask(taskId, DelegateWorkflowTaskRequest.builder()
                .delegateUsername(SUPLENTE)
                .reason("Suplencia de 1 hora")
                .expiresAt(LocalDateTime.now().plusHours(1))
                .delegateAuthorities(ROLES_AUT)
                .build(), AUT, ROLES_AUT);

        // Simular vencimiento moviendo expiresAt al pasado en BD
        WorkflowTaskDelegation entity = delegationRepository.findById(del.getId()).orElseThrow();
        entity.setExpiresAt(LocalDateTime.now().minusMinutes(5));
        delegationRepository.saveAndFlush(entity);

        CompleteWorkflowTaskRequest approveReq = new CompleteWorkflowTaskRequest();
        approveReq.setAction("APPROVE");
        approveReq.setComment("Intento con delegación vencida");

        assertThrows(AccessDeniedException.class, () ->
                workflowService.completeTask(taskId, approveReq, SUPLENTE, ROLES_AUT));

        WorkflowTaskDelegation refreshed = delegationRepository.findById(del.getId()).orElseThrow();
        assertEquals("EXPIRED", refreshed.getStatus());
    }

    @Test
    void reasignacionAdministrativa_ySeguridadSoD() {
        String taskId = startAndAdvanceToAuthorization("DEL-REASSIGN-001");

        // No admin no puede reasignar administrativamente
        assertThrows(AccessDeniedException.class, () ->
                workflowService.reassignTask(taskId, ReassignWorkflowTaskRequest.builder()
                        .newAssignee(SUPLENTE)
                        .reason("Intento sin rol admin")
                        .newAssigneeAuthorities(ROLES_AUT)
                        .build(), AUT, ROLES_AUT));

        // Segregación de funciones: no se puede delegar al solicitante original
        assertThrows(AccessDeniedException.class, () ->
                workflowService.delegateTask(taskId, DelegateWorkflowTaskRequest.builder()
                        .delegateUsername(SOL)
                        .reason("Auto-aprobación prohibida")
                        .delegateAuthorities(ROLES_AUT)
                        .build(), AUT, ROLES_AUT));

        // Segregación de funciones en reasignación administrativa: tampoco se puede reasignar al solicitante original
        assertThrows(AccessDeniedException.class, () ->
                workflowService.reassignTask(taskId, ReassignWorkflowTaskRequest.builder()
                        .newAssignee(SOL)
                        .reason("Auto-aprobación por reasignación prohibida")
                        .newAssigneeAuthorities(ROLES_AUT)
                        .build(), "admin_wf", ROLES_ADMIN));

        // En reasignación administrativa (no delegación temporal), un usuario destino sin permiso compatible con candidateGroups es rechazado
        assertThrows(AccessDeniedException.class, () ->
                workflowService.reassignTask(taskId, ReassignWorkflowTaskRequest.builder()
                        .newAssignee("usuario_sin_permiso")
                        .reason("Sin rol CC")
                        .newAssigneeAuthorities(Set.of("POLIZA_EV_COMPRADOR"))
                        .build(), "admin_wf", ROLES_ADMIN));

        // Admin autorizado reasigna correctamente
        WorkflowTaskDelegationDTO reassigned = workflowService.reassignTask(taskId, ReassignWorkflowTaskRequest.builder()
                .newAssignee(SUPLENTE)
                .reason("Cambio organizacional")
                .newAssigneeAuthorities(ROLES_AUT)
                .build(), "admin_wf", ROLES_ADMIN);
        assertEquals("REASSIGNMENT", reassigned.getDelegationType());
        assertEquals("ACTIVE", reassigned.getStatus());
        assertEquals(SUPLENTE, reassigned.getDelegatedTo());
    }

    @Test
    void bandejaSustituto_muestraSoloDelegacionVigenteYOcultaTrasRevocarOVencer() {
        String sustitutoSinRol = "s2_comprador_inbox";
        Set<String> rolesComprador = Set.of("POLIZA_EV_COMPRADOR", "WORKFLOW_TAREA_COMPLETAR");

        // 1. Delegación activa: sustituto sin rol CC ve la tarea; tercero no la ve
        String taskId1 = startAndAdvanceToAuthorization("DEL-INBOX-001");
        workflowService.delegateTask(taskId1, DelegateWorkflowTaskRequest.builder()
                .delegateUsername(sustitutoSinRol)
                .reason("Ausencia puntual bandeja")
                .build(), AUT, ROLES_AUT);

        var inboxSustituto = workflowService.getMyTasks(sustitutoSinRol, rolesComprador, null, "POLIZA_ELECTRONICA");
        assertEquals(1, inboxSustituto.stream().filter(t -> taskId1.equals(t.getTaskId())).count());
        var inboxTercero = workflowService.getMyTasks("tercero_ajeno", rolesComprador, null, "POLIZA_ELECTRONICA");
        assertTrue(inboxTercero.stream().noneMatch(t -> taskId1.equals(t.getTaskId())));

        // 2. Tras revocar: sustituto deja de ver la tarea
        workflowService.revokeDelegation(taskId1, RevokeDelegationRequest.builder().reason("Revocada").build(), AUT, ROLES_AUT);
        var inboxTrasRevocar = workflowService.getMyTasks(sustitutoSinRol, rolesComprador, null, "POLIZA_ELECTRONICA");
        assertTrue(inboxTrasRevocar.stream().noneMatch(t -> taskId1.equals(t.getTaskId())));

        // 3. Delegación vencida: sustituto deja de ver la tarea
        String taskId2 = startAndAdvanceToAuthorization("DEL-INBOX-002");
        WorkflowTaskDelegationDTO del2 = workflowService.delegateTask(taskId2, DelegateWorkflowTaskRequest.builder()
                .delegateUsername(sustitutoSinRol)
                .expiresAt(LocalDateTime.now().plusMinutes(5))
                .reason("Delegación corta")
                .build(), AUT, ROLES_AUT);
        WorkflowTaskDelegation entity2 = delegationRepository.findById(del2.getId()).orElseThrow();
        entity2.setExpiresAt(LocalDateTime.now().minusMinutes(1));
        delegationRepository.saveAndFlush(entity2);

        var inboxTrasVencer = workflowService.getMyTasks(sustitutoSinRol, rolesComprador, null, "POLIZA_ELECTRONICA");
        assertTrue(inboxTrasVencer.stream().noneMatch(t -> taskId2.equals(t.getTaskId())));
    }
}
