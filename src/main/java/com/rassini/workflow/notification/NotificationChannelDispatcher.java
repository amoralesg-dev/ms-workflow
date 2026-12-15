package com.rassini.workflow.notification;

import com.rassini.workflow.entity.WorkflowNotificationOutbox;

public interface NotificationChannelDispatcher {

    NotificationChannel channel();

    /**
     * Despacha la notificación y devuelve una respuesta resumida del proveedor.
     * Lanza excepción en caso de fallo recuperable para activar reintento en Outbox.
     */
    String dispatch(WorkflowNotificationOutbox outbox);
}
