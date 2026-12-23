package com.agileorganizer.notification;

import com.agileorganizer.notification.dto.NotificationResponse;
import com.agileorganizer.security.AuthenticatedUser;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

    private final NotificationService notificationService;

    public NotificationController(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @GetMapping
    public List<NotificationResponse> list(@AuthenticationPrincipal AuthenticatedUser principal) {
        return notificationService.listForUser(principal.id());
    }

    @PatchMapping("/{id}/read")
    public NotificationResponse markAsRead(@PathVariable UUID id,
                                           @AuthenticationPrincipal AuthenticatedUser principal) {
        return notificationService.markAsRead(id, principal.id());
    }

    @PatchMapping("/read-all")
    public Map<String, Integer> markAllAsRead(@AuthenticationPrincipal AuthenticatedUser principal) {
        int updated = notificationService.markAllAsRead(principal.id());
        return Map.of("updatedCount", updated);
    }
}
