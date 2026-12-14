package com.rassini.workflow;

import com.rassini.workflow.dto.CompleteWorkflowTaskRequest;
import com.rassini.workflow.dto.StartWorkflowInstanceRequest;
import com.rassini.workflow.dto.WorkflowInstanceDTO;
import com.rassini.workflow.dto.WorkflowNotificationDTO;
import com.rassini.workflow.dto.WorkflowTaskDTO;
import com.rassini.workflow.exception.BusinessException;
import com.rassini.workflow.exception.DuplicateActionException;
import com.rassini.workflow.repository.WorkflowInstanceLinkRepository;
import com.rassini.workflow.repository.WorkflowNotificationReadRepository;
import com.rassini.workflow.repository.WorkflowNotificationRepository;
import com.rassini.workflow.repository.WorkflowTaskActionLogRepository;
import com.rassini.workflow.service.WorkflowEngineService;
import org.flowable.common.engine.api.FlowableOptimisticLockingException;
import org.flowable.common.engine.api.FlowableTaskAlreadyClaimedException;
import org.flowable.engine.RepositoryService;
import org.flowable.engine.RuntimeService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class WorkflowConcurrencyAndIdempotencyTest {

    @Autowired
    private RepositoryService repositoryService;

    @Autowired
    private RuntimeService runtimeService;

    @Autowired
    private WorkflowEngineService workflowService;

    @Autowired
    private WorkflowInstanceLinkRepository instanceLinkRepository;

    @Autowired
    private WorkflowTaskActionLogRepository actionLogRepository;

    @Autowired
    private WorkflowNotificationRepository notificationRepository;

    @Autowired
    private WorkflowNotificationReadRepository notificationReadRepository;

    @Autowired
    private MockMvc mockMvc;

    private static final String BPMN_CONC = """
            <?xml version="1.0" encoding="UTF-8"?>
            <definitions xmlns="http://www.omg.org/spec/BPMN/20100524/MODEL"
                         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
                         xmlns:flowable="http://flowable.org/bpmn"
                         targetNamespace="http://www.rassini.com/bpmn/conc">
                <process id="SOLICITUD_VACACIONES" name="Proceso Concurrencia" isExecutable="true">
                    <startEvent id="start_c"/>
                    <userTask id="ut_autorizacion_conc" name="Autorización Concurrente" flowable:candidateGroups="CH_CONC_AUT"/>
                    <exclusiveGateway id="gw_c"/>
                    <userTask id="ut_corregir_c" name="Corregir" flowable:assignee="${requestedBy}" flowable:candidateGroups="CH_CONC_CREAR"/>
                    <endEvent id="end_c"/>
                    <sequenceFlow id="fc1" sourceRef="start_c" targetRef="ut_autorizacion_conc"/>
                    <sequenceFlow id="fc2" sourceRef="ut_autorizacion_conc" targetRef="gw_c"/>
                    <sequenceFlow id="fc_yes" sourceRef="gw_c" targetRef="end_c">
                        <conditionExpression xsi:type="tFormalExpression"><![CDATA[${approved == true}]]></conditionExpression>
                    </sequenceFlow>
                    <sequenceFlow id="fc_no" sourceRef="gw_c" targetRef="ut_corregir_c">
                        <conditionExpression xsi:type="tFormalExpression"><![CDATA[${approved == false}]]></conditionExpression>
                    </sequenceFlow>
                    <sequenceFlow id="fc_ret" sourceRef="ut_corregir_c" targetRef="ut_autorizacion_conc"/>
                </process>
            </definitions>
            """;

    @Test
    void startInstanceSimultaneoYRepetido_conMismaIdempotencyKey_noDuplicaInstancias() throws Exception {
        String depId = deployConcBpmn();
        try {
            StartWorkflowInstanceRequest req = StartWorkflowInstanceRequest.builder()
                    .applicationCode("CAPITAL_HUMANO")
                    .processDefinitionKey("SOLICITUD_VACACIONES")
                    .businessKey("CONC-START-01")
                    .businessEntityType("VACACIONES")
                    .businessEntityId("8001")
                    .idempotencyKey("IDEM-CONC-START-8001")
                    .build();

            List<WorkflowInstanceDTO> results = runConcurrently(
                    () -> workflowService.startInstance(req, "sol.conc.1"),
                    () -> workflowService.startInstance(req, "sol.conc.1")
            );

            assertEquals(2, results.size());
            assertEquals(results.get(0).getProcessInstanceId(), results.get(1).getProcessInstanceId());

            // Repetido después de respuesta exitosa
            WorkflowInstanceDTO repeat = workflowService.startInstance(req, "sol.conc.1");
            assertEquals(results.get(0).getProcessInstanceId(), repeat.getProcessInstanceId());

            // Verificar exactamente 1 link y 1 instancia activa en Flowable
            long linkCount = instanceLinkRepository
                    .findByApplicationCodeAndBusinessEntityTypeAndBusinessEntityIdOrderByCreatedAtDesc("CAPITAL_HUMANO", "VACACIONES", "8001")
                    .size();
            long flowableCount = runtimeService.createProcessInstanceQuery()
                    .processInstanceBusinessKey("CONC-START-01")
                    .count();
            assertEquals(1, linkCount);
            assertEquals(1, flowableCount);
        } finally {
            repositoryService.deleteDeployment(depId, true);
        }
    }

    @Test
    void completeTaskSimultaneo_dobleClicAprobacion_soloUnoPersiste() throws Exception {
        String depId = deployConcBpmn();
        try {
            WorkflowInstanceDTO inst = startConcInstance("CONC-COMP-01", "8002", "sol.conc.2");
            String taskId = inst.getActiveTasks().get(0).getTaskId();
            CompleteWorkflowTaskRequest req = CompleteWorkflowTaskRequest.builder()
                    .action("APPROVE")
                    .comment("Doble clic")
                    .idempotencyKey("IDEM-DOUBLE-CLICK-8002")
                    .build();

            List<Object> outcomes = runConcurrentlyRaw(
                    () -> workflowService.completeTask(taskId, req, "jefe.conc.1", Set.of("CH_CONC_AUT")),
                    () -> workflowService.completeTask(taskId, req, "jefe.conc.1", Set.of("CH_CONC_AUT"))
            );

            long successes = outcomes.stream().filter(o -> o instanceof WorkflowInstanceDTO).count();
            long conflicts = outcomes.stream().filter(o -> isExpectedConflict(o)).count();
            assertEquals(1, successes, "Exactamente una aprobación debe tener éxito");
            assertEquals(1, conflicts, "La segunda debe fallar como conflicto controlado");
            assertEquals(1, actionLogRepository.findByProcessInstanceIdOrderByCreatedAtAsc(inst.getProcessInstanceId()).size());
        } finally {
            repositoryService.deleteDeployment(depId, true);
        }
    }

    @Test
    void claimSimultaneoEntreDosUsuarios_soloUnoReclama() throws Exception {
        String depId = deployConcBpmn();
        try {
            WorkflowInstanceDTO inst = startConcInstance("CONC-CLAIM-01", "8003", "sol.conc.3");
            String taskId = inst.getActiveTasks().get(0).getTaskId();

            List<Object> outcomes = runConcurrentlyRaw(
                    () -> workflowService.claimTask(taskId, "jefe.alpha", Set.of("CH_CONC_AUT")),
                    () -> workflowService.claimTask(taskId, "jefe.beta", Set.of("CH_CONC_AUT"))
            );

            long successes = outcomes.stream().filter(o -> o instanceof WorkflowTaskDTO).count();
            long conflicts = outcomes.stream().filter(o -> isExpectedConflict(o)).count();
            assertEquals(1, successes, "Solo un usuario debe poder reclamar la tarea");
            assertEquals(1, conflicts, "El segundo usuario debe recibir conflicto");
        } finally {
            repositoryService.deleteDeployment(depId, true);
        }
    }

    @Test
    void rejectYReturnConcurrente_soloUnaAccionPersiste() throws Exception {
        String depId = deployConcBpmn();
        try {
            WorkflowInstanceDTO inst = startConcInstance("CONC-REJRET-01", "8004", "sol.conc.4");
            String taskId = inst.getActiveTasks().get(0).getTaskId();

            List<Object> outcomes = runConcurrentlyRaw(
                    () -> workflowService.completeTask(taskId,
                            CompleteWorkflowTaskRequest.builder().action("REJECT").comment("Rechazo").build(),
                            "jefe.alpha", Set.of("CH_CONC_AUT")),
                    () -> workflowService.completeTask(taskId,
                            CompleteWorkflowTaskRequest.builder().action("RETURN").comment("Devolución").build(),
                            "jefe.beta", Set.of("CH_CONC_AUT"))
            );

            long successes = outcomes.stream().filter(o -> o instanceof WorkflowInstanceDTO).count();
            long conflicts = outcomes.stream().filter(o -> isExpectedConflict(o)).count();
            assertEquals(1, successes);
            assertEquals(1, conflicts);
            assertEquals(1, actionLogRepository.findByProcessInstanceIdOrderByCreatedAtAsc(inst.getProcessInstanceId()).size());
        } finally {
            repositoryService.deleteDeployment(depId, true);
        }
    }

    @Test
    void lecturaConcurrenteDeNotificacion_esIdempotenteYSinDuplicados() throws Exception {
        String depId = deployConcBpmn();
        try {
            WorkflowInstanceDTO inst = startConcInstance("CONC-NOTIF-01", "8005", "sol.conc.5");
            List<WorkflowNotificationDTO> notifs = workflowService.getMyNotifications(
                    "jefe.notif.conc", Set.of("CH_CONC_AUT"), true, "CAPITAL_HUMANO", null, null);
            Long notifId = notifs.stream()
                    .filter(n -> inst.getProcessInstanceId().equals(n.getProcessInstanceId()))
                    .findFirst().orElseThrow().getId();

            List<WorkflowNotificationDTO> results = runConcurrently(
                    () -> workflowService.markNotificationAsRead(notifId, "jefe.notif.conc", Set.of("CH_CONC_AUT")),
                    () -> workflowService.markNotificationAsRead(notifId, "jefe.notif.conc", Set.of("CH_CONC_AUT"))
            );

            assertEquals(2, results.size());
            assertTrue(results.get(0).isReadFlag());
            assertTrue(results.get(1).isReadFlag());
            long readRows = notificationReadRepository.findByUsername("jefe.notif.conc").stream()
                    .filter(r -> notifId.equals(r.getNotificationId()))
                    .count();
            assertEquals(1, readRows, "Solo debe persistirse 1 registro en workflow_notification_read");
        } finally {
            repositoryService.deleteDeployment(depId, true);
        }
    }

    @Test
    void rollbackAnteFalloControlado_yTrazabilidadXCorrelationIdEn409() throws Exception {
        String depId = deployConcBpmn();
        try {
            WorkflowInstanceDTO inst = startConcInstance("CONC-ROLLBACK-01", "8006", "sol.conc.6");
            String taskId = inst.getActiveTasks().get(0).getTaskId();

            // Fallo controlado: REJECT sin comentario -> rollback limpio sin registros parciales
            assertThrows(BusinessException.class, () -> workflowService.completeTask(
                    taskId,
                    CompleteWorkflowTaskRequest.builder().action("REJECT").build(),
                    "jefe.conc.6",
                    Set.of("CH_CONC_AUT")));
            assertEquals(0, actionLogRepository.findByProcessInstanceIdOrderByCreatedAtAsc(inst.getProcessInstanceId()).size());
            assertEquals(1, workflowService.getInstance(inst.getProcessInstanceId()).getActiveTasks().size());

            // Completar correctamente y luego reenviar con misma idempotencyKey vía HTTP con X-Correlation-Id -> 409 Conflict
            var jwtJefe = SecurityMockMvcRequestPostProcessors.jwt()
                    .jwt(j -> j.subject("jefe.conc.6"))
                    .authorities(
                            new SimpleGrantedAuthority("WORKFLOW_TAREA_COMPLETAR"),
                            new SimpleGrantedAuthority("CH_CONC_AUT"));
            String corrId = "corr-s0205-trace-001";
            String payload = "{\"action\":\"APPROVE\",\"comment\":\"OK\",\"idempotencyKey\":\"IDEM-HTTP-8006\"}";

            mockMvc.perform(post("/api/v1/workflows/tasks/{id}/complete", taskId)
                            .header("X-Correlation-Id", corrId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(payload)
                            .with(jwtJefe))
                    .andExpect(status().isOk())
                    .andExpect(header().string("X-Correlation-Id", corrId));

            mockMvc.perform(post("/api/v1/workflows/tasks/{id}/complete", taskId)
                            .header("X-Correlation-Id", corrId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(payload)
                            .with(jwtJefe))
                    .andExpect(status().isConflict())
                    .andExpect(header().string("X-Correlation-Id", corrId))
                    .andExpect(jsonPath("$.status").value(409))
                    .andExpect(jsonPath("$.correlationId").value(corrId));
        } finally {
            repositoryService.deleteDeployment(depId, true);
        }
    }

    private String deployConcBpmn() {
        return repositoryService.createDeployment()
                .name("test-conc-bpmn")
                .addString("SOLICITUD_VACACIONES.bpmn20.xml", BPMN_CONC)
                .deploy()
                .getId();
    }

    private WorkflowInstanceDTO startConcInstance(String bk, String entityId, String requestedBy) {
        return workflowService.startInstance(
                StartWorkflowInstanceRequest.builder()
                        .applicationCode("CAPITAL_HUMANO")
                        .processDefinitionKey("SOLICITUD_VACACIONES")
                        .businessKey(bk)
                        .businessEntityType("VACACIONES")
                        .businessEntityId(entityId)
                        .build(),
                requestedBy);
    }

    private <T> List<T> runConcurrently(Callable<T> c1, Callable<T> c2) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<T> f1 = pool.submit(() -> { ready.countDown(); start.await(5, TimeUnit.SECONDS); return c1.call(); });
            Future<T> f2 = pool.submit(() -> { ready.countDown(); start.await(5, TimeUnit.SECONDS); return c2.call(); });
            assertTrue(ready.await(5, TimeUnit.SECONDS));
            start.countDown();
            return List.of(f1.get(15, TimeUnit.SECONDS), f2.get(15, TimeUnit.SECONDS));
        } finally {
            pool.shutdownNow();
        }
    }

    private List<Object> runConcurrentlyRaw(Callable<?> c1, Callable<?> c2) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Callable<Object> w1 = () -> { ready.countDown(); start.await(5, TimeUnit.SECONDS); try { return c1.call(); } catch (Throwable t) { return t; } };
            Callable<Object> w2 = () -> { ready.countDown(); start.await(5, TimeUnit.SECONDS); try { return c2.call(); } catch (Throwable t) { return t; } };
            Future<Object> f1 = pool.submit(w1);
            Future<Object> f2 = pool.submit(w2);
            assertTrue(ready.await(5, TimeUnit.SECONDS));
            start.countDown();
            List<Object> out = new ArrayList<>();
            out.add(f1.get(15, TimeUnit.SECONDS));
            out.add(f2.get(15, TimeUnit.SECONDS));
            return out;
        } finally {
            pool.shutdownNow();
        }
    }

    private boolean isExpectedConflict(Object o) {
        return o instanceof DuplicateActionException
                || o instanceof FlowableOptimisticLockingException
                || o instanceof FlowableTaskAlreadyClaimedException
                || o instanceof org.springframework.dao.OptimisticLockingFailureException;
    }
}
