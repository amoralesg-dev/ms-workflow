package com.rassini.workflow;

import com.rassini.workflow.dto.CompleteWorkflowTaskRequest;
import com.rassini.workflow.dto.StartWorkflowInstanceRequest;
import com.rassini.workflow.dto.WorkflowInstanceDTO;
import com.rassini.workflow.repository.WorkflowInstanceLinkRepository;
import com.rassini.workflow.repository.WorkflowNotificationRepository;
import com.rassini.workflow.repository.WorkflowTaskActionLogRepository;
import com.rassini.workflow.service.WorkflowEngineService;
import org.flowable.engine.RepositoryService;
import org.flowable.engine.TaskService;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;

@SpringBootTest
@ActiveProfiles("test")
@org.springframework.test.context.TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:workflow_tx_test_db;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE"
})
class WorkflowTransactionalIntegrityTest {

    @Autowired
    private RepositoryService repositoryService;

    @Autowired
    private TaskService taskService;

    @Autowired
    private WorkflowEngineService workflowService;

    @Autowired
    private WorkflowTaskActionLogRepository actionLogRepository;

    @MockitoSpyBean
    private WorkflowInstanceLinkRepository instanceLinkRepository;

    @MockitoSpyBean
    private WorkflowNotificationRepository notificationRepository;

    private static final String BPMN_TX = """
            <?xml version="1.0" encoding="UTF-8"?>
            <definitions xmlns="http://www.omg.org/spec/BPMN/20100524/MODEL"
                         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
                         xmlns:flowable="http://flowable.org/bpmn"
                         targetNamespace="http://www.rassini.com/bpmn/tx">
                <process id="SOLICITUD_VACACIONES" name="Proceso TX Rollback" isExecutable="true">
                    <startEvent id="start_tx"/>
                    <userTask id="ut_autorizacion_tx" name="Autorización TX" flowable:candidateGroups="CH_TX_AUT"/>
                    <endEvent id="end_tx"/>
                    <sequenceFlow id="ftx1" sourceRef="start_tx" targetRef="ut_autorizacion_tx"/>
                    <sequenceFlow id="ftx2" sourceRef="ut_autorizacion_tx" targetRef="end_tx"/>
                </process>
            </definitions>
            """;

    @Test
    void falloInyectadoDespuesDeFlowableComplete_revierteFlowableYActionLog() {
        String depId = repositoryService.createDeployment()
                .name("test-tx-rollback")
                .addString("SOLICITUD_VACACIONES.bpmn20.xml", BPMN_TX)
                .deploy()
                .getId();
        try {
            WorkflowInstanceDTO inst = workflowService.startInstance(
                    StartWorkflowInstanceRequest.builder()
                            .applicationCode("CAPITAL_HUMANO")
                            .processDefinitionKey("SOLICITUD_VACACIONES")
                            .businessKey("TX-ROLLBACK-01")
                            .businessEntityType("VACACIONES")
                            .businessEntityId("9501")
                            .build(),
                    "sol.tx.1");
            String pid = inst.getProcessInstanceId();
            String taskId = inst.getActiveTasks().get(0).getTaskId();

            // Inyectar fallo justo al guardar workflow_instance_link (DESPUÉS de actionLogRepository.saveAndFlush y taskService.complete)
            Mockito.doThrow(new RuntimeException("Fallo inyectado post-Flowable"))
                    .when(instanceLinkRepository).save(any());

            assertThrows(RuntimeException.class, () -> workflowService.completeTask(
                    taskId,
                    CompleteWorkflowTaskRequest.builder().action("APPROVE").comment("Debe revertirse").build(),
                    "jefe.tx.1",
                    Set.of("CH_TX_AUT")));

            Mockito.reset(instanceLinkRepository);

            // Verificar rollback completo: la tarea en Flowable sigue activa y 0 action logs persistidos
            assertNotNull(taskService.createTaskQuery().taskId(taskId).singleResult(),
                    "Flowable debe revertir taskService.complete() al fallar la transacción Spring");
            assertEquals(0, actionLogRepository.findByProcessInstanceIdOrderByCreatedAtAsc(pid).size(),
                    "workflow_task_action_log no debe conservar registros tras rollback");
            assertEquals("ACTIVE", workflowService.getInstance(pid).getStatus());
        } finally {
            Mockito.reset(instanceLinkRepository);
            repositoryService.deleteDeployment(depId, true);
        }
    }

    @Test
    void falloInyectadoDespuesDeInsertarNotificacion_revierteNotificacionFlowableYActionLog() {
        String depId = repositoryService.createDeployment()
                .name("test-tx-notif-rollback")
                .addString("SOLICITUD_VACACIONES.bpmn20.xml", BPMN_TX)
                .deploy()
                .getId();
        try {
            WorkflowInstanceDTO inst = workflowService.startInstance(
                    StartWorkflowInstanceRequest.builder()
                            .applicationCode("CAPITAL_HUMANO")
                            .processDefinitionKey("SOLICITUD_VACACIONES")
                            .businessKey("TX-NOTIF-ROLLBACK-02")
                            .businessEntityType("VACACIONES")
                            .businessEntityId("9502")
                            .build(),
                    "sol.tx.2");
            String pid = inst.getProcessInstanceId();
            String taskId = inst.getActiveTasks().get(0).getTaskId();
            int initialNotifs = notificationRepository.findByProcessInstanceIdOrderByCreatedAtDesc(pid).size();

            // Permitir que se inserte la notificación PROCESS_COMPLETED y lanzar fallo justo después dentro de la misma transacción
            Mockito.doAnswer(invocation -> {
                Object saved = invocation.callRealMethod();
                throw new RuntimeException("Fallo inyectado tras guardar notificación");
            }).when(notificationRepository).save(any());

            assertThrows(RuntimeException.class, () -> workflowService.completeTask(
                    taskId,
                    CompleteWorkflowTaskRequest.builder().action("APPROVE").comment("Debe revertir notificación").build(),
                    "jefe.tx.2",
                    Set.of("CH_TX_AUT")));

            Mockito.reset(notificationRepository);

            // Confirmar rollback atómico: ninguna notificación huérfana, Flowable intacto y 0 action logs
            assertEquals(initialNotifs, notificationRepository.findByProcessInstanceIdOrderByCreatedAtDesc(pid).size(),
                    "La notificación insertada antes del fallo debe haberse revertido");
            assertNotNull(taskService.createTaskQuery().taskId(taskId).singleResult(),
                    "La tarea en Flowable debe seguir activa tras el rollback");
            assertEquals(0, actionLogRepository.findByProcessInstanceIdOrderByCreatedAtAsc(pid).size(),
                    "No debe quedar ningún registro en workflow_task_action_log");
        } finally {
            Mockito.reset(notificationRepository);
            repositoryService.deleteDeployment(depId, true);
        }
    }
}
