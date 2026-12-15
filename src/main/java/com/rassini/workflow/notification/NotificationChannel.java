package com.rassini.workflow.notification;

public enum NotificationChannel {
    IN_APP,
    EMAIL;

    public static NotificationChannel fromString(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("El canal de notificación es obligatorio (IN_APP o EMAIL)");
        }
        try {
            return NotificationChannel.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Canal no permitido: " + raw + ". Canales permitidos: IN_APP, EMAIL");
        }
    }
}
