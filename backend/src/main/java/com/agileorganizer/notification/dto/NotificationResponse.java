package com.agileorganizer.notification.dto;

import com.agileorganizer.notification.Notification;
import com.agileorganizer.notification.NotificationType;

import java.time.Instant;
import java.util.UUID;

public record NotificationResponse(
        UUID id,
        UUID projectId,
        NotificationType type,
        String message,
        String targetUrl,
        Boolean isRead,
        Instant createdAt
) {
    public static NotificationResponse from(Notification n) {
        return new NotificationResponse(
                n.getId(),
                n.getProject() != null ? n.getProject().getId() : null,
                n.getType(),
                n.getMessage(),
                n.getTargetUrl(),
                n.getIsRead(),
                n.getCreatedAt()
        );
    }
}
