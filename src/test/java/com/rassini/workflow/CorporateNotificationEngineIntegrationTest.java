package com.rassini.workflow;

import com.rassini.workflow.entity.WorkflowNotificationOutbox;
import com.rassini.workflow.entity.WorkflowNotificationRule;
import com.rassini.workflow.entity.WorkflowNotificationTemplate;
import com.rassini.workflow.notification.CorporateNotificationService;
import com.rassini.workflow.notification.NotificationChannel;
import com.rassini.workflow.notification.SimulatedEmailNotificationDispatcher;
import com.rassini.workflow.notification.WorkflowNotificationDomainEvent;
import com.rassini.workflow.notification.WorkflowNotificationEventType;
import com.rassini.workflow.repository.WorkflowNotificationDeliveryLogRepository;
import com.rassini.workflow.repository.WorkflowNotificationOutboxRepository;
import com.rassini.workflow.repository.WorkflowNotificationRepository;
import com.rassini.workflow.repository.WorkflowNotificationRuleRepository;
import com.rassini.workflow.repository.WorkflowNotificationTemplateRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CorporateNotificationEngineIntegrationTest {

    @Autowired private CorporateNotificationService notificationService;
    @Autowired private WorkflowNotificationRuleRepository ruleRepository;
    @Autowired private WorkflowNotificationTemplateRepository templateRepository;
    @Autowired private WorkflowNotificationOutboxRepository outboxRepository;
    @Autowired private WorkflowNotificationDeliveryLogRepository deliveryLogRepository;
    @Autowired private WorkflowNotificationRepository inAppRepository;
    @Autowired private SimulatedEmailNotificationDispatcher emailDispatcher;

    @BeforeEach
    void setUp() {
        emailDispatcher.clearSentEmails();
    }

    @Test
    void canalesPermitidosSoloInAppYEmail_rechazaWebhookSmsWhatsapp() {
        assertEquals(NotificationChannel.IN_APP, NotificationChannel.fromString("in_app"));
        assertEquals(NotificationChannel.EMAIL, NotificationChannel.fromString("EMAIL"));
        assertThrows(IllegalArgumentException.class, () -> NotificationChannel.fromString("WEBHOOK"));
        assertThrows(IllegalArgumentException.class, () -> NotificationChannel.fromString("SMS"));
        assertThrows(IllegalArgumentException.class, () -> NotificationChannel.fromString("WHATSAPP"));
    }

    @Test
    void certificacionMultiAplicacion_aislamientoReglasPlantillasOutboxIdempotenciaYReintentos() {
        LocalDateTime now = LocalDateTime.now();

        // APP_A_VACACIONES: habilita IN_APP + EMAIL con plantilla personalizada
        templateRepository.save(WorkflowNotificationTemplate.builder()
                .templateCode("TPL_VAC_ASSIGNED")
                .applicationCode("APP_A_VACACIONES")
                .channel("EMAIL")
                .subjectTemplate("[Vacaciones] Tarea {{taskName}} - Folio {{businessKey}}")
                .bodyTemplate("Hola {{recipientUser}}, tienes la tarea {{taskName}}. Enlace: {{actionUrl}}")
                .active(true)
                .createdAt(now).updatedAt(now)
                .build());

        ruleRepository.save(WorkflowNotificationRule.builder()
                .applicationCode("APP_A_VACACIONES")
                .eventType(WorkflowNotificationEventType.TASK_ASSIGNED.name())
                .channel("IN_APP")
                .enabled(true)
                .createdAt(now).updatedAt(now)
                .build());
        ruleRepository.save(WorkflowNotificationRule.builder()
                .applicationCode("APP_A_VACACIONES")
                .eventType(WorkflowNotificationEventType.TASK_ASSIGNED.name())
                .channel("EMAIL")
                .templateCode("TPL_VAC_ASSIGNED")
                .enabled(true)
                .createdAt(now).updatedAt(now)
                .build());

        // APP_B_VIATICOS: habilita SOLO IN_APP (sin EMAIL)
        ruleRepository.save(WorkflowNotificationRule.builder()
                .applicationCode("APP_B_VIATICOS")
                .eventType(WorkflowNotificationEventType.TASK_ASSIGNED.name())
                .channel("IN_APP")
                .enabled(true)
                .createdAt(now).updatedAt(now)
                .build());

        // 1. Evento en APP_A_VACACIONES -> genera 1 IN_APP + 1 EMAIL y audita entregas
        WorkflowNotificationDomainEvent evtA = WorkflowNotificationDomainEvent.builder()
                .eventId("CERT-A-001")
                .eventType(WorkflowNotificationEventType.TASK_ASSIGNED)
                .applicationCode("APP_A_VACACIONES")
                .processDefinitionKey("SOLICITUD_VACACIONES_CERT")
                .processInstanceId("inst-vac-1")
                .taskId("task-vac-1")
                .taskDefinitionKey("ut_aprobar_vacaciones")
                .taskName("Aprobar Vacaciones")
                .businessKey("VAC-2026-001")
                .recipientUser("jefe.vacaciones")
                .recipientEmail("jefe.vacaciones@rassini.local")
                .variables(Map.of("dias", 5))
                .build();

        List<Long> idsA = notificationService.enqueueEvent(evtA);
        assertEquals(2, idsA.size());

        // Deduplicación: re-emitir el mismo eventId no crea duplicados
        assertTrue(notificationService.enqueueEvent(evtA).isEmpty());

        // Verificar que EMAIL se renderizó con plantilla y enlace seguro sin tokens
        assertEquals(1, emailDispatcher.getSentEmails().size());
        WorkflowNotificationOutbox sentMail = emailDispatcher.getSentEmails().get(0);
        assertEquals("[Vacaciones] Tarea Aprobar Vacaciones - Folio VAC-2026-001", sentMail.getSubject());
        assertTrue(sentMail.getActionUrl().contains("/workflows/mis-aprobaciones?app=APP_A_VACACIONES&taskId=task-vac-1"));
        assertFalse(sentMail.getActionUrl().contains("token="));

        // Verificar auditoría de entrega en workflow_notification_delivery_log
        for (Long outboxId : idsA) {
            WorkflowNotificationOutbox o = outboxRepository.findById(outboxId).orElseThrow();
            assertEquals("SENT", o.getStatus());
            assertEquals(1, deliveryLogRepository.findByOutboxIdOrderByAttemptNumberAsc(outboxId).size());
        }

        // Verificar reutilización de tabla workflow_notification (IN_APP)
        assertTrue(inAppRepository.findByRecipientUserOrRecipientRoleInOrderByCreatedAtDesc("jefe.vacaciones", List.of("__NONE__"))
                .stream().anyMatch(n -> "APP_A_VACACIONES".equals(n.getApplicationCode()) && "task-vac-1".equals(n.getTaskId())));

        // 2. Evento en APP_B_VIATICOS -> SOLO IN_APP (0 correos nuevos)
        WorkflowNotificationDomainEvent evtB = WorkflowNotificationDomainEvent.builder()
                .eventId("CERT-B-001")
                .eventType(WorkflowNotificationEventType.TASK_ASSIGNED)
                .applicationCode("APP_B_VIATICOS")
                .processDefinitionKey("SOLICITUD_VIATICOS_CERT")
                .processInstanceId("inst-via-1")
                .taskId("task-via-1")
                .taskName("Aprobar Viáticos")
                .businessKey("VIA-2026-001")
                .recipientUser("jefe.viaticos")
                .build();

        List<Long> idsB = notificationService.enqueueEvent(evtB);
        assertEquals(1, idsB.size());
        assertEquals(1, emailDispatcher.getSentEmails().size(), "APP_B solo tiene IN_APP, no debe enviar EMAIL");

        // 3. Prueba de reintento y recuperación en Outbox
        WorkflowNotificationOutbox failing = outboxRepository.save(WorkflowNotificationOutbox.builder()
                .dedupKey("CERT-RETRY-001:EMAIL")
                .applicationCode("APP_A_VACACIONES")
                .eventType(WorkflowNotificationEventType.TASK_DELEGATED.name())
                .channel("EMAIL")
                .recipientUser(null)
                .recipientEmail(null)
                .subject("Prueba reintento")
                .body("Cuerpo prueba")
                .status("PENDING")
                .retryCount(0)
                .maxRetries(3)
                .nextRetryAt(now.minusSeconds(5))
                .createdAt(now)
                .build());

        assertFalse(notificationService.dispatchOutboxById(failing.getId()));
        WorkflowNotificationOutbox afterFail = outboxRepository.findById(failing.getId()).orElseThrow();
        assertEquals("RETRY", afterFail.getStatus());
        assertEquals(1, afterFail.getRetryCount());

        // Corregir destinatario y ejecutar recuperación
        afterFail.setRecipientEmail("recuperado@rassini.local");
        afterFail.setNextRetryAt(LocalDateTime.now().minusSeconds(1));
        outboxRepository.saveAndFlush(afterFail);

        assertEquals(1, notificationService.processPendingOutbox());
        WorkflowNotificationOutbox afterRetry = outboxRepository.findById(failing.getId()).orElseThrow();
        assertEquals("SENT", afterRetry.getStatus());
        assertEquals(2, afterRetry.getRetryCount());
        assertEquals(2, deliveryLogRepository.findByOutboxIdOrderByAttemptNumberAsc(failing.getId()).size());
    }
}
