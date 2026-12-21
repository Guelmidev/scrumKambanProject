package com.agileorganizer.notification;

import com.agileorganizer.exception.BusinessException;
import com.agileorganizer.notification.dto.NotificationResponse;
import com.agileorganizer.project.Project;
import com.agileorganizer.user.User;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class NotificationService {

    private final NotificationRepository notificationRepository;

    public NotificationService(NotificationRepository notificationRepository) {
        this.notificationRepository = notificationRepository;
    }

    @Transactional
    public Notification notify(User recipient, Project project, NotificationType type, String message, String targetUrl) {
        Notification notification = new Notification();
        notification.setUser(recipient);
        notification.setProject(project);
        notification.setType(type);
        notification.setMessage(truncate(message, 255));
        notification.setTargetUrl(truncate(targetUrl, 255));
        notification.setIsRead(false);
        notification.setCreatedAt(Instant.now());
        return notificationRepository.save(notification);
    }

    @Transactional(readOnly = true)
    public List<NotificationResponse> listForUser(UUID userId) {
        return notificationRepository.findByUserIdOrderByCreatedAtDesc(userId)
                .stream()
                .map(NotificationResponse::from)
                .toList();
    }

    @Transactional
    public NotificationResponse markAsRead(UUID notificationId, UUID userId) {
        Notification notification = notificationRepository.findByIdAndUserId(notificationId, userId)
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "Notificación no encontrada.",
                        "Verifica el identificador de la notificación."
                ));
        notification.setIsRead(true);
        return NotificationResponse.from(notificationRepository.save(notification));
    }

    private String truncate(String value, int maxLen) {
        if (value == null) {
            return "";
        }
        return value.length() <= maxLen ? value : value.substring(0, maxLen);
    }
}
