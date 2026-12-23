package com.agileorganizer.project;

import com.agileorganizer.calendar.CalendarService;
import com.agileorganizer.chat.ExternalChatWebhookService;
import com.agileorganizer.exception.BusinessException;
import com.agileorganizer.media.ItemAttachmentRepository;
import com.agileorganizer.media.StorageService;
import com.agileorganizer.project.dto.CreateProjectRequest;
import com.agileorganizer.project.dto.ProjectResponse;
import com.agileorganizer.project.dto.UpdateProjectSettingsRequest;
import com.agileorganizer.realtime.RealtimeHub;
import com.agileorganizer.security.TeamAccessGuard;
import com.agileorganizer.sprint.Sprint;
import com.agileorganizer.sprint.SprintRepository;
import com.agileorganizer.sprint.SprintStatus;
import com.agileorganizer.team.TeamMember;
import com.agileorganizer.team.TeamRole;
import com.agileorganizer.team.TeamService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.text.Normalizer;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
public class ProjectService {

    private final ProjectRepository projectRepository;
    private final TeamAccessGuard teamAccessGuard;
    private final TeamService teamService;
    private final SprintRepository sprintRepository;
    private final CalendarService calendarService;
    private final ExternalChatWebhookService externalChatWebhookService;
    private final ItemAttachmentRepository attachmentRepository;
    private final StorageService storageService;
    private final RealtimeHub realtimeHub;

    public ProjectService(ProjectRepository projectRepository,
                          TeamAccessGuard teamAccessGuard,
                          TeamService teamService,
                          SprintRepository sprintRepository,
                          CalendarService calendarService,
                          ExternalChatWebhookService externalChatWebhookService,
                          ItemAttachmentRepository attachmentRepository,
                          StorageService storageService,
                          RealtimeHub realtimeHub) {
        this.projectRepository = projectRepository;
        this.teamAccessGuard = teamAccessGuard;
        this.teamService = teamService;
        this.sprintRepository = sprintRepository;
        this.calendarService = calendarService;
        this.externalChatWebhookService = externalChatWebhookService;
        this.attachmentRepository = attachmentRepository;
        this.storageService = storageService;
        this.realtimeHub = realtimeHub;
    }

    @Transactional
    public ProjectResponse createProject(UUID teamId, UUID userId, CreateProjectRequest request) {
        TeamMember membership = teamAccessGuard.requireRole(teamId, userId, TeamRole.OWNER, TeamRole.PO, TeamRole.SM);

        Project project = new Project();
        project.setTeam(membership.getTeam());
        project.setName(request.name().trim());
        project.setProjectKey(resolveProjectKey(request.projectKey(), request.name()));
        project.setMethodology(request.methodology() != null ? request.methodology() : Methodology.SCRUM);
        project = projectRepository.save(project);

        String invitationCode = null;
        if (Boolean.TRUE.equals(request.useBasicTemplate())) {
            invitationCode = teamService.ensureActiveCodeInvitation(membership.getTeam(), membership.getUser());
            if (project.getMethodology() == Methodology.SCRUM) {
                LocalDate todayUtc = LocalDate.now(ZoneOffset.UTC);
                Sprint draftSprint = new Sprint();
                draftSprint.setProject(project);
                draftSprint.setName("Sprint 1");
                draftSprint.setGoal("Primer sprint borrador");
                draftSprint.setStartDate(todayUtc);
                draftSprint.setEndDate(todayUtc.plusDays(14));
                draftSprint.setStatus(SprintStatus.PLANNED);
                draftSprint.setInitialCommittedPoints(0);
                draftSprint = sprintRepository.save(draftSprint);
                calendarService.createDefaultDailyEvent(project, draftSprint, membership.getUser());
            }
        }

        return ProjectResponse.from(project, membership.getRole(), invitationCode);
    }

    @Transactional(readOnly = true)
    public ProjectResponse getProject(UUID projectId, UUID userId) {
        TeamAccessGuard.ProjectContext ctx = teamAccessGuard.requireProjectMembership(projectId, userId);
        return ProjectResponse.from(ctx.project(), ctx.membership().getRole(), null);
    }

    @Transactional
    public ProjectResponse updateSettings(UUID projectId, UUID userId, UpdateProjectSettingsRequest request) {
        TeamAccessGuard.ProjectContext ctx = teamAccessGuard.requireProjectRole(
                projectId, userId, TeamRole.OWNER, TeamRole.PO, TeamRole.SM);
        Project project = ctx.project();

        if (request.methodology() != null) {
            project.setMethodology(request.methodology());
        }
        if (request.wipInProgressLimit() != null) {
            project.setWipInProgressLimit(request.wipInProgressLimit());
        }
        if (request.wipReviewLimit() != null) {
            project.setWipReviewLimit(request.wipReviewLimit());
        }
        if (request.autoMoveToReviewOnPush() != null) {
            project.setAutoMoveToReviewOnPush(request.autoMoveToReviewOnPush());
        }
        if (request.simpleUseInReview() != null) {
            project.setSimpleUseInReview(request.simpleUseInReview());
        }
        if (request.approvalMode() != null) {
            project.setApprovalMode(request.approvalMode());
        }
        if (request.githubRepoUrl() != null) {
            String trimmed = request.githubRepoUrl().trim();
            project.setGithubRepoUrl(trimmed.isEmpty() ? null : trimmed);
        }
        if (request.githubWebhookSecret() != null) {
            String trimmed = request.githubWebhookSecret().trim();
            project.setGithubWebhookSecret(trimmed.isEmpty() ? null : trimmed);
        }
        if (request.chatWebhookUrl() != null) {
            String trimmed = request.chatWebhookUrl().trim();
            if (!trimmed.isEmpty() && !externalChatWebhookService.isValidWebhookUrl(trimmed)) {
                throw new BusinessException(
                        HttpStatus.BAD_REQUEST,
                        "VALIDATION_ERROR",
                        "La URL del webhook de chat no es válida o apunta a una red privada.",
                        "Usa una URL https:// pública válida (por ejemplo, de Slack, Discord o Teams)."
                );
            }
            project.setChatWebhookUrl(trimmed.isEmpty() ? null : trimmed);
        }

        return ProjectResponse.from(projectRepository.save(project), ctx.membership().getRole(), null);
    }

    @Transactional
    public void deleteProject(UUID projectId, UUID userId) {
        TeamAccessGuard.ProjectContext ctx = teamAccessGuard.requireProjectRole(
                projectId, userId, TeamRole.OWNER);
        Project project = ctx.project();
        String logoKey = storageService.extractKeyFromUrl(project.getLogoUrl());
        String bannerKey = storageService.extractKeyFromUrl(project.getBannerUrl());
        List<String> attachmentKeys = attachmentRepository.findStorageKeysByProjectId(projectId);

        projectRepository.delete(project);
        projectRepository.flush();

        Runnable cleanup = () -> {
            realtimeHub.disconnectProject(projectId);
            storageService.deleteBrandingQuietly(logoKey);
            storageService.deleteBrandingQuietly(bannerKey);
            for (String key : attachmentKeys) {
                storageService.deleteQuietly(key);
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    cleanup.run();
                }
            });
        } else {
            cleanup.run();
        }
    }

    private String resolveProjectKey(String requestedKey, String name) {
        if (requestedKey != null && !requestedKey.isBlank()) {
            String cleaned = Normalizer.normalize(requestedKey, Normalizer.Form.NFD)
                    .replaceAll("\\p{M}", "")
                    .toUpperCase(Locale.ROOT)
                    .replaceAll("[^A-Z0-9]", "");
            if (!cleaned.isEmpty()) {
                return cleaned.length() > 10 ? cleaned.substring(0, 10) : cleaned;
            }
        }
        String derived = Normalizer.normalize(name, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toUpperCase(Locale.ROOT)
                .replaceAll("[^A-Z0-9]", "");
        if (derived.isEmpty()) {
            return "PRJ";
        }
        return derived.length() > 3 ? derived.substring(0, 3) : derived;
    }
}
