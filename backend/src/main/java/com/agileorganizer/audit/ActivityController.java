package com.agileorganizer.audit;

import com.agileorganizer.audit.dto.AuditLogResponse;
import com.agileorganizer.audit.dto.DailyStandupResponse;
import com.agileorganizer.exception.BusinessException;
import com.agileorganizer.item.BacklogItem;
import com.agileorganizer.item.BacklogItemRepository;
import com.agileorganizer.security.AuthenticatedUser;
import com.agileorganizer.security.TeamAccessGuard;
import com.agileorganizer.team.TeamRole;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
public class ActivityController {

    private final AuditLogRepository auditLogRepository;
    private final BacklogItemRepository backlogItemRepository;
    private final TeamAccessGuard teamAccessGuard;
    private final DailyStandupService dailyStandupService;

    public ActivityController(AuditLogRepository auditLogRepository,
                              BacklogItemRepository backlogItemRepository,
                              TeamAccessGuard teamAccessGuard,
                              DailyStandupService dailyStandupService) {
        this.auditLogRepository = auditLogRepository;
        this.backlogItemRepository = backlogItemRepository;
        this.teamAccessGuard = teamAccessGuard;
        this.dailyStandupService = dailyStandupService;
    }

    @GetMapping("/api/projects/{projectId}/activity")
    @Transactional(readOnly = true)
    public List<AuditLogResponse> getProjectActivity(
            @PathVariable UUID projectId,
            @RequestParam(defaultValue = "30") int limit,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        teamAccessGuard.requireProjectRole(
                projectId,
                principal.id(),
                TeamRole.OWNER,
                TeamRole.PO,
                TeamRole.SM
        );
        int safeLimit = Math.max(1, Math.min(limit, 100));
        return auditLogRepository.findRecentByProjectId(projectId, PageRequest.of(0, safeLimit))
                .stream()
                .map(AuditLogResponse::from)
                .toList();
    }

    @GetMapping("/api/items/{itemId}/activity")
    @Transactional(readOnly = true)
    public List<AuditLogResponse> getItemActivity(
            @PathVariable UUID itemId,
            @RequestParam(defaultValue = "30") int limit,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        BacklogItem item = backlogItemRepository.findByIdAndDeletedAtIsNull(itemId)
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "Tarea no encontrada.",
                        "Recarga el tablero e inténtalo de nuevo."
                ));
        teamAccessGuard.requireProjectMembership(item.getProject().getId(), principal.id());
        int safeLimit = Math.max(1, Math.min(limit, 100));
        return auditLogRepository.findRecentByItemId(itemId, PageRequest.of(0, safeLimit))
                .stream()
                .map(AuditLogResponse::from)
                .toList();
    }

    @GetMapping("/api/projects/{projectId}/daily-standup")
    public DailyStandupResponse getDailyStandup(
            @PathVariable UUID projectId,
            @RequestParam(defaultValue = "me") String scope,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return dailyStandupService.generate(projectId, principal.id(), scope);
    }
}
