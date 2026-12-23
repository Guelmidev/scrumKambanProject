package com.agileorganizer.github;

import com.agileorganizer.audit.AuditLogService;
import com.agileorganizer.chat.ExternalChatWebhookService;
import com.agileorganizer.exception.BusinessException;
import com.agileorganizer.github.dto.GitHubCommitLinkResponse;
import com.agileorganizer.github.dto.GitHubDryRunRequest;
import com.agileorganizer.github.dto.GitHubDryRunResponse;
import com.agileorganizer.item.BacklogItem;
import com.agileorganizer.item.BacklogItemRepository;
import com.agileorganizer.item.ItemService;
import com.agileorganizer.item.ItemStatus;
import com.agileorganizer.item.dto.BacklogItemResponse;
import com.agileorganizer.notification.NotificationService;
import com.agileorganizer.notification.NotificationType;
import com.agileorganizer.project.ApprovalMode;
import com.agileorganizer.project.Methodology;
import com.agileorganizer.project.Project;
import com.agileorganizer.project.ProjectRepository;
import com.agileorganizer.realtime.RealtimeHub;
import com.agileorganizer.security.TeamAccessGuard;
import com.agileorganizer.sprint.SprintRepository;
import com.agileorganizer.sprint.SprintStatus;
import com.agileorganizer.team.TeamMember;
import com.agileorganizer.team.TeamMemberRepository;
import com.agileorganizer.team.TeamRole;
import com.agileorganizer.user.User;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.time.Instant;
import java.util.*;

@Service
public class GitHubWebhookService {

    private static final Logger log = LoggerFactory.getLogger(GitHubWebhookService.class);
    private static final Set<ItemStatus> ACTIVE_CANDIDATE_STATUSES =
            Set.of(ItemStatus.TODO, ItemStatus.IN_PROGRESS, ItemStatus.IN_REVIEW);

    private final ProjectRepository projectRepository;
    private final TeamMemberRepository teamMemberRepository;
    private final BacklogItemRepository backlogItemRepository;
    private final GitHubCommitLinkRepository commitLinkRepository;
    private final GitHubHmacVerifier hmacVerifier;
    private final CommitMatcherService commitMatcherService;
    private final AuditLogService auditLogService;
    private final NotificationService notificationService;
    private final TeamAccessGuard teamAccessGuard;
    private final SprintRepository sprintRepository;
    private final ItemService itemService;
    private final RealtimeHub realtimeHub;
    private final ExternalChatWebhookService externalChatWebhookService;
    private final ObjectMapper objectMapper;

    public GitHubWebhookService(ProjectRepository projectRepository,
                                TeamMemberRepository teamMemberRepository,
                                BacklogItemRepository backlogItemRepository,
                                GitHubCommitLinkRepository commitLinkRepository,
                                GitHubHmacVerifier hmacVerifier,
                                CommitMatcherService commitMatcherService,
                                AuditLogService auditLogService,
                                NotificationService notificationService,
                                TeamAccessGuard teamAccessGuard,
                                SprintRepository sprintRepository,
                                ItemService itemService,
                                RealtimeHub realtimeHub,
                                ExternalChatWebhookService externalChatWebhookService,
                                ObjectMapper objectMapper) {
        this.projectRepository = projectRepository;
        this.teamMemberRepository = teamMemberRepository;
        this.backlogItemRepository = backlogItemRepository;
        this.commitLinkRepository = commitLinkRepository;
        this.hmacVerifier = hmacVerifier;
        this.commitMatcherService = commitMatcherService;
        this.auditLogService = auditLogService;
        this.notificationService = notificationService;
        this.teamAccessGuard = teamAccessGuard;
        this.sprintRepository = sprintRepository;
        this.itemService = itemService;
        this.realtimeHub = realtimeHub;
        this.externalChatWebhookService = externalChatWebhookService;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public Map<String, Object> processWebhook(UUID projectId,
                                              String eventType,
                                              String deliveryId,
                                              String signatureHeader,
                                              byte[] rawBody) {
        Project project = projectRepository.findById(projectId)
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "Proyecto no encontrado.",
                        "Verifica la URL del webhook configurada en GitHub."
                ));

        if (!hmacVerifier.verify(rawBody, project.getGithubWebhookSecret(), signatureHeader)) {
            throw new BusinessException(
                    HttpStatus.UNAUTHORIZED,
                    "INVALID_WEBHOOK_SIGNATURE",
                    "Firma HMAC-SHA256 del webhook ausente o inválida.",
                    "Configura el mismo secreto en Ajustes del proyecto y en GitHub Webhooks."
            );
        }

        if ("ping".equalsIgnoreCase(eventType)) {
            return Map.of("status", "pong");
        }

        if (eventType != null && !eventType.isBlank() && !"push".equalsIgnoreCase(eventType)) {
            return Map.of("status", "ignored", "reason", "unsupported_event");
        }

        if (deliveryId != null && !deliveryId.isBlank() && commitLinkRepository.existsByDeliveryId(deliveryId)) {
            return Map.of("status", "duplicate", "deliveryId", deliveryId);
        }

        JsonNode payload;
        try {
            payload = objectMapper.readTree(rawBody != null && rawBody.length > 0 ? rawBody : "{}".getBytes());
        } catch (IOException ex) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    "El payload JSON del webhook no es válido.",
                    "Configura Content type como 'application/json' en GitHub Webhooks."
            );
        }

        String branch = extractBranch(textOrNull(payload, "ref"));
        String compareUrl = textOrNull(payload, "compare");
        JsonNode commitsNode = payload.path("commits");
        int commitCount = commitsNode.isArray() ? commitsNode.size() : 0;

        JsonNode primaryCommit = resolvePrimaryCommit(payload, commitsNode, commitCount);
        if (primaryCommit == null) {
            return Map.of("status", "ignored", "reason", "no_commits");
        }

        String commitMessage = textOrNull(primaryCommit, "message");
        if (commitMessage == null || commitMessage.isBlank()) {
            return Map.of("status", "ignored", "reason", "empty_commit_message");
        }

        String commitSha = resolveCommitSha(primaryCommit);
        String commitUrl = textOrNull(primaryCommit, "url");
        if (commitUrl == null || commitUrl.isBlank()) {
            commitUrl = compareUrl != null ? compareUrl : "";
        }
        String effectiveCompareUrl = (commitCount > 1 && compareUrl != null && !compareUrl.isBlank())
                ? compareUrl
                : null;

        String authorUsername = firstNonBlank(
                textOrNull(primaryCommit.path("author"), "username"),
                textOrNull(payload.path("sender"), "login"),
                textOrNull(payload.path("pusher"), "username"),
                textOrNull(payload.path("pusher"), "name")
        );
        String authorEmail = firstNonBlank(
                textOrNull(primaryCommit.path("author"), "email"),
                textOrNull(payload.path("pusher"), "email")
        );

        List<TeamMember> teamMembers = teamMemberRepository.findByTeamIdWithUser(project.getTeam().getId());
        User matchedAuthor = resolveTeamAuthor(teamMembers, primaryCommit, payload);
        if (matchedAuthor == null) {
            log.info("Ignoring webhook delivery '{}' for project '{}': author not in team.", deliveryId, projectId);
            return Map.of("status", "ignored", "reason", "author_not_in_team");
        }

        List<BacklogItem> allProjectItems =
                backlogItemRepository.findByProjectIdAndDeletedAtIsNullOrderByPositionAscCreatedAtAsc(projectId);
        List<BacklogItem> authorActiveItems = allProjectItems.stream()
                .filter(it -> it.getAssignee() != null && it.getAssignee().getId().equals(matchedAuthor.getId()))
                .filter(it -> ACTIVE_CANDIDATE_STATUSES.contains(it.getStatus()))
                .toList();

        CommitMatcherService.MatchResult matchResult =
                commitMatcherService.match(commitMessage, allProjectItems, authorActiveItems);
        if (!matchResult.isMatched()) {
            return Map.of("status", "ignored", "reason", "no_match");
        }

        BacklogItem targetItem = matchResult.matchedItem();
        String persistedDeliveryId = (deliveryId != null && !deliveryId.isBlank())
                ? deliveryId
                : UUID.randomUUID().toString();

        GitHubCommitLink link = new GitHubCommitLink();
        link.setItem(targetItem);
        link.setDeliveryId(truncate(persistedDeliveryId, 100));
        link.setCommitSha(truncate(commitSha, 40));
        link.setCommitMessage(commitMessage);
        link.setBranch(truncate(branch, 150));
        link.setAuthorUsername(truncate(authorUsername, 100));
        link.setAuthorEmail(truncate(authorEmail, 255));
        link.setCommitUrl(commitUrl);
        link.setCompareUrl(effectiveCompareUrl);
        link.setMatchScore(matchResult.matchScore());
        link.setStatus(matchResult.status());
        link.setFilesChanged(countChangedFiles(primaryCommit));
        link.setCreatedAt(Instant.now());
        link = commitLinkRepository.saveAndFlush(link);

        auditLogService.log(
                project,
                targetItem,
                targetItem.getSprintId(),
                matchedAuthor,
                "githubCommit",
                null,
                link.getStatus().name() + ":" + shortSha(link.getCommitSha())
        );

        boolean movedToReview = false;
        boolean wipBlocked = false;
        if (link.getStatus() == CommitLinkStatus.LINKED && targetItem.getStatus() != ItemStatus.DONE) {
            AutoMoveOutcome outcome = tryAutoMoveToReview(project, targetItem, matchedAuthor, teamMembers);
            movedToReview = outcome == AutoMoveOutcome.MOVED;
            wipBlocked = outcome == AutoMoveOutcome.WIP_BLOCKED;
        }

        realtimeHub.publishToProject(projectId, "board:changed",
                Map.of("itemId", targetItem.getId().toString(), "action", "github_push"));
        externalChatWebhookService.sendAsync(
                project.getChatWebhookUrl(),
                "[" + project.getName() + "] Push en GitHub (" + link.getStatus().name() + ") → "
                        + targetItem.getItemKey() + ": " + shortSha(link.getCommitSha())
        );

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("status", link.getStatus().name());
        response.put("deliveryId", link.getDeliveryId());
        response.put("itemId", targetItem.getId().toString());
        response.put("itemKey", targetItem.getItemKey());
        response.put("linkId", link.getId().toString());
        response.put("matchScore", link.getMatchScore());
        response.put("movedToReview", movedToReview);
        response.put("wipBlocked", wipBlocked);
        return response;
    }

    @Transactional
    public BacklogItemResponse confirmCommitLink(UUID itemId, UUID linkId, UUID userId) {
        BacklogItem item = backlogItemRepository.findByIdAndDeletedAtIsNull(itemId)
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "Tarea no encontrada o eliminada.",
                        "Recarga el tablero para actualizar la vista."
                ));

        TeamAccessGuard.ProjectContext ctx = teamAccessGuard.requireProjectMembership(item.getProject().getId(), userId);
        ensureSprintNotClosed(item.getSprintId());
        Project project = ctx.project();
        User actor = ctx.membership().getUser();

        GitHubCommitLink link = commitLinkRepository.findByIdAndItemId(linkId, itemId)
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "Enlace de commit no encontrado para esta tarea.",
                        "Recarga el detalle de la tarea e inténtalo de nuevo."
                ));

        if (link.getStatus() == CommitLinkStatus.SUGGESTED) {
            link.setStatus(CommitLinkStatus.LINKED);
            commitLinkRepository.saveAndFlush(link);

            auditLogService.log(
                    project,
                    item,
                    item.getSprintId(),
                    actor,
                    "githubCommitConfirmed",
                    CommitLinkStatus.SUGGESTED.name(),
                    CommitLinkStatus.LINKED.name() + ":" + shortSha(link.getCommitSha())
            );

            if (item.getStatus() != ItemStatus.DONE) {
                List<TeamMember> teamMembers = teamMemberRepository.findByTeamIdWithUser(project.getTeam().getId());
                tryAutoMoveToReview(project, item, actor, teamMembers);
            }
            realtimeHub.publishToProject(project.getId(), "board:changed",
                    Map.of("itemId", item.getId().toString(), "action", "commit_confirmed"));
        }

        return itemService.getItem(itemId, userId);
    }

    @Transactional
    public BacklogItemResponse dismissCommitLink(UUID itemId, UUID linkId, UUID userId) {
        BacklogItem item = backlogItemRepository.findByIdAndDeletedAtIsNull(itemId)
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "Tarea no encontrada o eliminada.",
                        "Recarga el tablero para actualizar la vista."
                ));

        TeamAccessGuard.ProjectContext ctx = teamAccessGuard.requireProjectMembership(item.getProject().getId(), userId);
        ensureSprintNotClosed(item.getSprintId());
        Project project = ctx.project();
        User actor = ctx.membership().getUser();

        GitHubCommitLink link = commitLinkRepository.findByIdAndItemId(linkId, itemId)
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "Enlace de commit no encontrado para esta tarea.",
                        "Recarga el detalle de la tarea e inténtalo de nuevo."
                ));

        if (link.getStatus() == CommitLinkStatus.SUGGESTED) {
            link.setStatus(CommitLinkStatus.IGNORED);
            commitLinkRepository.saveAndFlush(link);

            auditLogService.log(
                    project,
                    item,
                    item.getSprintId(),
                    actor,
                    "githubCommitDismissed",
                    CommitLinkStatus.SUGGESTED.name(),
                    CommitLinkStatus.IGNORED.name() + ":" + shortSha(link.getCommitSha())
            );
            realtimeHub.publishToProject(project.getId(), "board:changed",
                    Map.of("itemId", item.getId().toString(), "action", "commit_dismissed"));
        }

        return itemService.getItem(itemId, userId);
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> listRecentDeliveries(UUID projectId, UUID userId) {
        teamAccessGuard.requireProjectMembership(projectId, userId);
        return commitLinkRepository.findRecentByProjectId(projectId, PageRequest.of(0, 15))
                .stream()
                .map(link -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("link", GitHubCommitLinkResponse.from(link));
                    row.put("itemKey", link.getItem().getItemKey());
                    row.put("itemTitle", link.getItem().getTitle());
                    return row;
                })
                .toList();
    }

    @Transactional(readOnly = true)
    public GitHubDryRunResponse dryRunMatch(UUID projectId, UUID userId, GitHubDryRunRequest request) {
        teamAccessGuard.requireProjectMembership(projectId, userId);
        List<BacklogItem> allProjectItems =
                backlogItemRepository.findByProjectIdAndDeletedAtIsNullOrderByPositionAscCreatedAtAsc(projectId);

        List<BacklogItem> activeCandidates = allProjectItems.stream()
                .filter(it -> ACTIVE_CANDIDATE_STATUSES.contains(it.getStatus()))
                .filter(it -> request.authorId() == null
                        || (it.getAssignee() != null && it.getAssignee().getId().equals(request.authorId())))
                .toList();

        CommitMatcherService.MatchResult result = commitMatcherService.match(
                request.commitMessage(), allProjectItems, activeCandidates);

        List<GitHubDryRunResponse.MatchCandidate> candidates = commitMatcherService
                .scoreCandidates(request.commitMessage(), activeCandidates)
                .stream()
                .limit(5)
                .map(c -> new GitHubDryRunResponse.MatchCandidate(
                        c.item().getId(),
                        c.item().getItemKey(),
                        c.item().getTitle(),
                        c.item().getStatus().name(),
                        c.score(),
                        c.keywordMatches()
                ))
                .toList();

        GitHubDryRunResponse.MatchCandidate best = null;
        if (result.matchedItem() != null) {
            BacklogItem m = result.matchedItem();
            int kwHits = candidates.stream()
                    .filter(c -> c.itemId().equals(m.getId()))
                    .mapToInt(GitHubDryRunResponse.MatchCandidate::keywordMatches)
                    .findFirst()
                    .orElse(0);
            best = new GitHubDryRunResponse.MatchCandidate(
                    m.getId(),
                    m.getItemKey(),
                    m.getTitle(),
                    m.getStatus().name(),
                    result.matchScore(),
                    kwHits
            );
        }

        return new GitHubDryRunResponse(
                request.commitMessage(),
                result.status(),
                result.explicitKeyMatch(),
                best,
                candidates
        );
    }

    private Integer countChangedFiles(JsonNode commit) {
        if (commit == null || commit.isMissingNode() || commit.isNull()) {
            return null;
        }
        Set<String> files = new HashSet<>();
        for (String field : List.of("added", "modified", "removed")) {
            JsonNode arr = commit.path(field);
            if (arr.isArray()) {
                for (JsonNode n : arr) {
                    if (n.isTextual()) {
                        files.add(n.asText());
                    }
                }
            }
        }
        return files.isEmpty() ? null : files.size();
    }

    private AutoMoveOutcome tryAutoMoveToReview(Project project,
                                                BacklogItem item,
                                                User actor,
                                                List<TeamMember> teamMembers) {
        if (!Boolean.TRUE.equals(project.getAutoMoveToReviewOnPush())) {
            return AutoMoveOutcome.SKIPPED;
        }
        if (isSprintClosed(item.getSprintId())) {
            return AutoMoveOutcome.SKIPPED;
        }
        ItemStatus currentStatus = item.getStatus();
        if (currentStatus != ItemStatus.TODO && currentStatus != ItemStatus.IN_PROGRESS) {
            return AutoMoveOutcome.SKIPPED;
        }
        if (project.getMethodology() == Methodology.SIMPLE && !Boolean.TRUE.equals(project.getSimpleUseInReview())) {
            return AutoMoveOutcome.SKIPPED;
        }

        if (project.getMethodology() != Methodology.SIMPLE) {
            int limit = project.getWipReviewLimit();
            long currentInReview = (project.getMethodology() == Methodology.SCRUM && item.getSprintId() != null)
                    ? backlogItemRepository.countByProjectIdAndSprintIdAndStatusAndDeletedAtIsNull(
                    project.getId(), item.getSprintId(), ItemStatus.IN_REVIEW)
                    : backlogItemRepository.countByProjectIdAndStatusAndDeletedAtIsNull(
                    project.getId(), ItemStatus.IN_REVIEW);

            if (currentInReview >= limit) {
                auditLogService.log(
                        project,
                        item,
                        item.getSprintId(),
                        actor,
                        "githubAutoMoveBlocked",
                        currentStatus.name(),
                        "WIP_LIMIT_EXCEEDED:IN_REVIEW(" + currentInReview + "/" + limit + ")"
                );
                String boardUrl = "/projects/" + project.getId() + "/board?item=" + item.getId();
                String message = "Commit enlazado a " + item.getItemKey()
                        + ", pero no se movió a In Review por límite WIP (" + currentInReview + "/" + limit + ").";
                notifyUniqueRecipients(project, item, actor, teamMembers, message, boardUrl, true);
                return AutoMoveOutcome.WIP_BLOCKED;
            }
        }

        Instant now = Instant.now();
        item.setStatus(ItemStatus.IN_REVIEW);
        item.setStatusChangedAt(now);
        if (item.getStartedAt() == null) {
            item.setStartedAt(now);
        }
        backlogItemRepository.saveAndFlush(item);

        auditLogService.log(project, item, item.getSprintId(), actor, "status", currentStatus.name(), ItemStatus.IN_REVIEW.name());

        String boardUrl = "/projects/" + project.getId() + "/board?item=" + item.getId();
        String message = "La tarea " + item.getItemKey() + " pasó automáticamente a revisión tras un push en GitHub.";
        notifyUniqueRecipients(project, item, actor, teamMembers, message, boardUrl, false);
        return AutoMoveOutcome.MOVED;
    }

    private void notifyUniqueRecipients(Project project,
                                        BacklogItem item,
                                        User actor,
                                        List<TeamMember> teamMembers,
                                        String message,
                                        String url,
                                        boolean includeActor) {
        Set<UUID> notified = new HashSet<>();
        UUID assigneeId = item.getAssignee() != null ? item.getAssignee().getId() : null;

        if (includeActor && actor != null && notified.add(actor.getId())) {
            notificationService.notify(actor, project, NotificationType.REVIEW_REQUESTED, message, url);
        }

        for (TeamMember member : teamMembers) {
            UUID memberUserId = member.getUser().getId();
            if (!includeActor && actor != null && memberUserId.equals(actor.getId())) {
                continue;
            }
            boolean isReviewer;
            if (project.getApprovalMode() == ApprovalMode.PEER_REVIEW) {
                isReviewer = !memberUserId.equals(assigneeId);
            } else {
                isReviewer = member.getRole() == TeamRole.OWNER
                        || member.getRole() == TeamRole.PO
                        || member.getRole() == TeamRole.SM;
            }
            if (isReviewer && notified.add(memberUserId)) {
                notificationService.notify(member.getUser(), project, NotificationType.REVIEW_REQUESTED, message, url);
            }
        }
    }

    private User resolveTeamAuthor(List<TeamMember> teamMembers, JsonNode primaryCommit, JsonNode payload) {
        List<String> usernameCandidates = List.of(
                nullToEmpty(textOrNull(primaryCommit.path("author"), "username")),
                nullToEmpty(textOrNull(payload.path("sender"), "login")),
                nullToEmpty(textOrNull(payload.path("pusher"), "username")),
                nullToEmpty(textOrNull(payload.path("pusher"), "name"))
        );

        for (String candidate : usernameCandidates) {
            if (candidate.isBlank()) {
                continue;
            }
            for (TeamMember member : teamMembers) {
                String gh = member.getUser().getGithubUsername();
                if (gh != null && !gh.isBlank() && gh.equalsIgnoreCase(candidate)) {
                    return member.getUser();
                }
            }
        }

        List<String> emailCandidates = List.of(
                nullToEmpty(textOrNull(primaryCommit.path("author"), "email")),
                nullToEmpty(textOrNull(payload.path("pusher"), "email"))
        );

        for (String candidate : emailCandidates) {
            if (candidate.isBlank()) {
                continue;
            }
            for (TeamMember member : teamMembers) {
                String email = member.getUser().getEmail();
                if (email != null && !email.isBlank() && email.equalsIgnoreCase(candidate)) {
                    return member.getUser();
                }
            }
        }
        return null;
    }

    private JsonNode resolvePrimaryCommit(JsonNode payload, JsonNode commitsNode, int commitCount) {
        JsonNode headCommit = payload.path("head_commit");
        if (headCommit.isObject() && !headCommit.isEmpty()) {
            return headCommit;
        }
        if (commitCount > 0) {
            return commitsNode.get(commitCount - 1);
        }
        return null;
    }

    private String resolveCommitSha(JsonNode commit) {
        String id = textOrNull(commit, "id");
        if (id != null && !id.isBlank()) {
            return id;
        }
        String sha = textOrNull(commit, "sha");
        if (sha != null && !sha.isBlank()) {
            return sha;
        }
        return "0000000";
    }

    private String extractBranch(String ref) {
        if (ref == null || ref.isBlank()) {
            return "main";
        }
        if (ref.startsWith("refs/heads/")) {
            return ref.substring("refs/heads/".length());
        }
        return ref;
    }

    private String textOrNull(JsonNode node, String field) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return null;
        }
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) {
            return null;
        }
        String text = value.asText();
        return text.isBlank() ? null : text;
    }

    private String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return null;
    }

    private String nullToEmpty(String value) {
        return value != null ? value : "";
    }

    private String shortSha(String sha) {
        if (sha == null) {
            return "";
        }
        return sha.length() <= 7 ? sha : sha.substring(0, 7);
    }

    private String truncate(String value, int maxLen) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLen ? value : value.substring(0, maxLen);
    }

    private boolean isSprintClosed(UUID sprintId) {
        return sprintId != null && sprintRepository.findById(sprintId)
                .map(s -> s.getStatus() == SprintStatus.CLOSED)
                .orElse(false);
    }

    private void ensureSprintNotClosed(UUID sprintId) {
        if (isSprintClosed(sprintId)) {
            throw new BusinessException(
                    HttpStatus.CONFLICT,
                    "SPRINT_CLOSED_IMMUTABLE",
                    "Un sprint cerrado es inmutable y sus tareas no pueden modificarse.",
                    "Crea un nuevo sprint planificado o trabaja en el sprint activo."
            );
        }
    }

    private enum AutoMoveOutcome {
        MOVED,
        WIP_BLOCKED,
        SKIPPED
    }
}
