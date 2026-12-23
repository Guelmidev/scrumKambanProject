package com.agileorganizer.item;

import com.agileorganizer.audit.AuditLogService;
import com.agileorganizer.chat.ExternalChatWebhookService;
import com.agileorganizer.chat.MentionParser;
import com.agileorganizer.exception.BusinessException;
import com.agileorganizer.github.CommitLinkStatus;
import com.agileorganizer.github.GitHubCommitLink;
import com.agileorganizer.github.GitHubCommitLinkRepository;
import com.agileorganizer.github.dto.GitHubCommitLinkResponse;
import com.agileorganizer.item.dto.*;
import com.agileorganizer.media.ItemAttachment;
import com.agileorganizer.media.ItemAttachmentRepository;
import com.agileorganizer.media.dto.AttachmentResponse;
import com.agileorganizer.notification.NotificationService;
import com.agileorganizer.notification.NotificationType;
import com.agileorganizer.project.ApprovalMode;
import com.agileorganizer.project.Methodology;
import com.agileorganizer.project.Project;
import com.agileorganizer.project.ProjectRepository;
import com.agileorganizer.realtime.RealtimeHub;
import com.agileorganizer.security.TeamAccessGuard;
import com.agileorganizer.sprint.Sprint;
import com.agileorganizer.sprint.SprintRepository;
import com.agileorganizer.sprint.SprintStatus;
import com.agileorganizer.team.TeamMember;
import com.agileorganizer.team.TeamMemberRepository;
import com.agileorganizer.team.TeamRole;
import com.agileorganizer.user.User;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;

@Service
public class ItemService {

    private static final Set<Integer> VALID_STORY_POINTS = Set.of(1, 2, 3, 5, 8, 13);

    private final BacklogItemRepository backlogItemRepository;
    private final ChecklistItemRepository checklistItemRepository;
    private final TaskCommentRepository taskCommentRepository;
    private final GitHubCommitLinkRepository commitLinkRepository;
    private final ItemAttachmentRepository attachmentRepository;
    private final ItemDependencyRepository itemDependencyRepository;
    private final ProjectRepository projectRepository;
    private final SprintRepository sprintRepository;
    private final TeamMemberRepository teamMemberRepository;
    private final TeamAccessGuard teamAccessGuard;
    private final AuditLogService auditLogService;
    private final NotificationService notificationService;
    private final RealtimeHub realtimeHub;
    private final ExternalChatWebhookService externalChatWebhookService;

    public ItemService(BacklogItemRepository backlogItemRepository,
                       ChecklistItemRepository checklistItemRepository,
                       TaskCommentRepository taskCommentRepository,
                       GitHubCommitLinkRepository commitLinkRepository,
                       ItemAttachmentRepository attachmentRepository,
                       ItemDependencyRepository itemDependencyRepository,
                       ProjectRepository projectRepository,
                       SprintRepository sprintRepository,
                       TeamMemberRepository teamMemberRepository,
                       TeamAccessGuard teamAccessGuard,
                       AuditLogService auditLogService,
                       NotificationService notificationService,
                       RealtimeHub realtimeHub,
                       ExternalChatWebhookService externalChatWebhookService) {
        this.backlogItemRepository = backlogItemRepository;
        this.checklistItemRepository = checklistItemRepository;
        this.taskCommentRepository = taskCommentRepository;
        this.commitLinkRepository = commitLinkRepository;
        this.attachmentRepository = attachmentRepository;
        this.itemDependencyRepository = itemDependencyRepository;
        this.projectRepository = projectRepository;
        this.sprintRepository = sprintRepository;
        this.teamMemberRepository = teamMemberRepository;
        this.teamAccessGuard = teamAccessGuard;
        this.auditLogService = auditLogService;
        this.notificationService = notificationService;
        this.realtimeHub = realtimeHub;
        this.externalChatWebhookService = externalChatWebhookService;
    }

    @Transactional(readOnly = true)
    public List<BacklogItemResponse> listItems(UUID projectId,
                                               UUID userId,
                                               ItemStatus status,
                                               UUID assigneeId,
                                               Boolean blocked,
                                               String q,
                                               UUID sprintId) {
        return listItems(projectId, userId, status, assigneeId, blocked, q, sprintId, null, null);
    }

    @Transactional(readOnly = true)
    public List<BacklogItemResponse> listItems(UUID projectId,
                                               UUID userId,
                                               ItemStatus status,
                                               UUID assigneeId,
                                               Boolean blocked,
                                               String q,
                                               UUID sprintId,
                                               Integer page,
                                               Integer size) {
        teamAccessGuard.requireProjectMembership(projectId, userId);

        Specification<BacklogItem> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("project").get("id"), projectId));
            predicates.add(cb.isNull(root.get("deletedAt")));

            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (assigneeId != null) {
                predicates.add(cb.equal(root.get("assignee").get("id"), assigneeId));
            }
            if (blocked != null) {
                predicates.add(cb.equal(root.get("isBlocked"), blocked));
            }
            if (sprintId != null) {
                predicates.add(cb.equal(root.get("sprintId"), sprintId));
            }
            if (q != null && !q.isBlank()) {
                String pattern = "%" + q.trim().toLowerCase(Locale.ROOT) + "%";
                Subquery<UUID> commentSub = query.subquery(UUID.class);
                Root<TaskComment> commentRoot = commentSub.from(TaskComment.class);
                commentSub.select(commentRoot.get("item").get("id"))
                        .where(
                                cb.equal(commentRoot.get("item").get("id"), root.get("id")),
                                cb.like(cb.lower(commentRoot.get("content")), pattern)
                        );
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("title")), pattern),
                        cb.like(cb.lower(root.get("itemKey")), pattern),
                        cb.like(cb.lower(cb.coalesce(root.get("description"), "")), pattern),
                        cb.exists(commentSub)
                ));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Sort sort = Sort.by(Sort.Order.asc("position"), Sort.Order.asc("createdAt"));
        List<BacklogItem> items = (page != null && size != null && page >= 0 && size > 0)
                ? backlogItemRepository.findAll(spec, PageRequest.of(page, Math.min(size, 200), sort)).getContent()
                : backlogItemRepository.findAll(spec, sort);

        if (items.isEmpty()) {
            return List.of();
        }

        List<UUID> itemIds = items.stream().map(BacklogItem::getId).toList();
        Map<UUID, List<GitHubCommitLink>> linksByItem = new HashMap<>();
        for (GitHubCommitLink link : commitLinkRepository.findByItemIdInOrderByCreatedAtDesc(itemIds)) {
            linksByItem.computeIfAbsent(link.getItem().getId(), ignored -> new ArrayList<>()).add(link);
        }
        Map<UUID, Long> attachmentCounts = new HashMap<>();
        for (ItemAttachment att : attachmentRepository.findByItemIdInWithUploaderOrderByCreatedAtDesc(itemIds)) {
            attachmentCounts.merge(att.getItem().getId(), 1L, Long::sum);
        }
        // Single grouped query for checklist counts (eliminates N+1)
        Map<UUID, long[]> checklistCounts = new HashMap<>();
        for (Object[] row : checklistItemRepository.countGroupedByItemIds(itemIds)) {
            UUID rowItemId = (UUID) row[0];
            long total = ((Number) row[1]).longValue();
            long completed = row[2] != null ? ((Number) row[2]).longValue() : 0L;
            checklistCounts.put(rowItemId, new long[]{total, completed});
        }
        // Single batch query for open blockers per item
        Map<UUID, Long> openBlockersByItem = new HashMap<>();
        for (ItemDependency dep : itemDependencyRepository.findByItemIdInWithDependsOn(itemIds)) {
            BacklogItem blocker = dep.getDependsOn();
            if (blocker != null && blocker.getDeletedAt() == null && blocker.getStatus() != ItemStatus.DONE) {
                openBlockersByItem.merge(dep.getItem().getId(), 1L, Long::sum);
            }
        }

        return items.stream()
                .map(item -> {
                    List<GitHubCommitLink> links = linksByItem.getOrDefault(item.getId(), List.of());
                    String latestCommitUrl = resolveLatestCommitUrl(links);
                    boolean hasSuggested = hasSuggestedCommit(links);
                    UUID latestSuggestedId = resolveLatestSuggestedCommitLinkId(links);
                    List<GitHubCommitLinkResponse> linkDtos = links.stream()
                            .map(GitHubCommitLinkResponse::from)
                            .toList();
                    long[] cl = checklistCounts.getOrDefault(item.getId(), new long[]{0L, 0L});
                    return BacklogItemResponse.from(
                            item,
                            cl[0],
                            cl[1],
                            List.of(),
                            List.of(),
                            latestCommitUrl,
                            hasSuggested,
                            latestSuggestedId,
                            linkDtos,
                            attachmentCounts.getOrDefault(item.getId(), 0L),
                            List.of(),
                            List.of(),
                            List.of(),
                            openBlockersByItem.getOrDefault(item.getId(), 0L)
                    );
                })
                .toList();
    }

    @Transactional(readOnly = true)
    public BacklogItemResponse getItem(UUID itemId, UUID userId) {
        BacklogItem item = findActiveItemOrThrow(itemId);
        teamAccessGuard.requireProjectMembership(item.getProject().getId(), userId);
        return toDetailedResponse(item);
    }

    @Transactional
    public BacklogItemResponse createItem(UUID projectId, UUID userId, CreateItemRequest request) {
        TeamAccessGuard.ProjectContext ctx = teamAccessGuard.requireProjectRole(
                projectId, userId, TeamRole.OWNER, TeamRole.PO, TeamRole.SM);
        Project project = ctx.project();
        User actor = ctx.membership().getUser();

        validateStoryPoints(request.storyPoints());

        Sprint targetSprint = null;
        if (request.sprintId() != null) {
            targetSprint = resolveProjectSprint(project.getId(), request.sprintId());
            if (targetSprint.getStatus() == SprintStatus.CLOSED) {
                throw sprintClosedImmutable();
            }
        }

        Project lockedProject = projectRepository.findByIdForUpdate(project.getId())
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "Proyecto no encontrado.",
                        "Verifica que el proyecto exista o recarga la página."
                ));
        int nextSeq = lockedProject.getItemSequence() + 1;
        lockedProject.setItemSequence(nextSeq);
        projectRepository.save(lockedProject);
        project = lockedProject;

        BacklogItem item = new BacklogItem();
        item.setProject(project);
        item.setSprintId(request.sprintId());
        if (targetSprint != null && targetSprint.getStatus() == SprintStatus.ACTIVE) {
            item.setAddedAfterSprintStart(true);
        }
        item.setItemKey(project.getProjectKey() + "-" + nextSeq);
        item.setTitle(request.title().trim());
        item.setDescription(request.description());
        item.setType(request.type() != null ? request.type() : ItemType.TASK);
        item.setStatus(request.status() != null ? request.status() : ItemStatus.BACKLOG);
        item.setPriority(request.priority() != null ? request.priority() : Priority.MEDIUM);
        item.setStoryPoints(request.storyPoints());
        item.setKeywords(request.keywords() != null ? request.keywords() : List.of());
        item.setPosition(request.position() != null ? request.position() : 0);
        item.setScheduledStart(request.scheduledStart());
        item.setScheduledEnd(request.scheduledEnd());
        validateScheduleRange(item.getScheduledStart(), item.getScheduledEnd());

        if (request.assigneeId() != null) {
            item.setAssignee(resolveTeamUser(project.getTeam().getId(), request.assigneeId()));
        }

        if (item.getStatus() == ItemStatus.IN_PROGRESS) {
            item.setStartedAt(Instant.now());
        } else if (item.getStatus() == ItemStatus.DONE) {
            Instant now = Instant.now();
            item.setStartedAt(now);
            item.setCompletedAt(now);
        }

        item = backlogItemRepository.saveAndFlush(item);

        auditLogService.log(project, item, item.getSprintId(), actor, "status", null, item.getStatus().name());
        if (targetSprint != null) {
            auditLogService.log(project, item, targetSprint.getId(), actor, "sprintId", null, targetSprint.getId().toString());
        }
        if (item.getAssignee() != null && !item.getAssignee().getId().equals(actor.getId())) {
            notificationService.notify(
                    item.getAssignee(),
                    project,
                    NotificationType.ASSIGNED,
                    "Te han asignado la tarea " + item.getItemKey() + ": " + item.getTitle(),
                    "/projects/" + project.getId() + "/board?item=" + item.getId()
            );
        }
        realtimeHub.publishToProject(project.getId(), "board:changed", Map.of("itemId", item.getId().toString(), "action", "created"));
        return toDetailedResponse(item);
    }

    @Transactional
    public BacklogItemResponse updateItem(UUID itemId, UUID userId, UpdateItemRequest request) {
        BacklogItem item = findActiveItemOrThrow(itemId);
        TeamAccessGuard.ProjectContext ctx = teamAccessGuard.requireProjectMembership(item.getProject().getId(), userId);
        TeamRole role = ctx.membership().getRole();
        User actor = ctx.membership().getUser();

        verifyVersionIfProvided(item, request.version());

        Sprint currentSprint = item.getSprintId() != null
                ? sprintRepository.findById(item.getSprintId()).orElse(null)
                : null;
        if (currentSprint != null && currentSprint.getStatus() == SprintStatus.CLOSED) {
            throw sprintClosedImmutable();
        }

        boolean touchesRestrictedFields = request.title() != null
                || request.description() != null
                || request.type() != null
                || request.priority() != null
                || request.keywords() != null
                || request.assigneeId() != null
                || Boolean.TRUE.equals(request.unassign())
                || request.scheduledStart() != null
                || request.scheduledEnd() != null
                || request.sprintId() != null
                || Boolean.TRUE.equals(request.unassignSprint())
                || request.position() != null;

        if (role == TeamRole.DEV && touchesRestrictedFields) {
            throw new BusinessException(
                    HttpStatus.FORBIDDEN,
                    "FORBIDDEN_ROLE",
                    "Un DEV solo puede editar la estimación (storyPoints) y el bloqueo (isBlocked/blockReason).",
                    "Solicita a un OWNER, PO o SM que actualice los demás campos de la tarea."
            );
        }

        if (request.storyPoints() != null && Boolean.TRUE.equals(request.clearStoryPoints())) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    "No puedes enviar puntos de historia y solicitar limpiarlos al mismo tiempo.",
                    "Elige un valor Fibonacci o limpia la estimación, no ambas opciones."
            );
        }
        if (request.storyPoints() != null || Boolean.TRUE.equals(request.clearStoryPoints())) {
            if (role == TeamRole.DEV && currentSprint != null && currentSprint.getStatus() == SprintStatus.ACTIVE) {
                throw new BusinessException(
                        HttpStatus.FORBIDDEN,
                        "FORBIDDEN_ROLE",
                        "Un DEV no puede cambiar la estimación de una tarea dentro de un sprint ACTIVE.",
                        "Solo se permite editar storyPoints en el backlog o en un sprint PLANNED."
                );
            }
            if (Boolean.TRUE.equals(request.clearStoryPoints())) {
                Integer oldPoints = item.getStoryPoints();
                if (oldPoints != null) {
                    item.setStoryPoints(null);
                    auditLogService.log(
                            item.getProject(), item, item.getSprintId(), actor,
                            "storyPoints",
                            oldPoints.toString(),
                            null
                    );
                }
            } else {
                validateStoryPoints(request.storyPoints());
                Integer oldPoints = item.getStoryPoints();
                if (!Objects.equals(oldPoints, request.storyPoints())) {
                    item.setStoryPoints(request.storyPoints());
                    auditLogService.log(
                            item.getProject(), item, item.getSprintId(), actor,
                            "storyPoints",
                            oldPoints != null ? oldPoints.toString() : null,
                            request.storyPoints().toString()
                    );
                }
            }
        }

        if (request.isBlocked() != null) {
            item.setIsBlocked(request.isBlocked());
        }
        if (request.blockReason() != null) {
            String trimmed = request.blockReason().trim();
            item.setBlockReason(trimmed.isEmpty() ? null : trimmed);
        }

        if (role != TeamRole.DEV) {
            if (request.title() != null) {
                String trimmed = request.title().trim();
                if (trimmed.isEmpty()) {
                    throw new BusinessException(
                            HttpStatus.BAD_REQUEST,
                            "VALIDATION_ERROR",
                            "El título no puede estar vacío.",
                            "Introduce un título válido."
                    );
                }
                item.setTitle(trimmed);
            }
            if (request.description() != null) {
                item.setDescription(request.description());
            }
            if (request.type() != null) {
                item.setType(request.type());
            }
            if (request.priority() != null) {
                item.setPriority(request.priority());
            }
            if (request.keywords() != null) {
                item.setKeywords(request.keywords());
            }
            if (request.position() != null) {
                item.setPosition(request.position());
            }
            if (request.scheduledStart() != null) {
                item.setScheduledStart(request.scheduledStart());
            }
            if (request.scheduledEnd() != null) {
                item.setScheduledEnd(request.scheduledEnd());
            }
            validateScheduleRange(item.getScheduledStart(), item.getScheduledEnd());
            if (Boolean.TRUE.equals(request.unassignSprint())) {
                if (item.getSprintId() != null) {
                    if (currentSprint != null && currentSprint.getStatus() == SprintStatus.ACTIVE) {
                        throw new BusinessException(
                                HttpStatus.CONFLICT,
                                "CANNOT_UNASSIGN_ACTIVE_SPRINT",
                                "No se puede desasignar una tarea directamente de un sprint ACTIVE desde aquí.",
                                "Cierra el sprint con carry-over al Backlog."
                        );
                    }
                    UUID oldSprint = item.getSprintId();
                    ItemStatus oldStatus = item.getStatus();
                    item.setSprintId(null);
                    item.setAddedAfterSprintStart(false);
                    if (oldStatus != ItemStatus.BACKLOG) {
                        item.setStatus(ItemStatus.BACKLOG);
                        item.setStatusChangedAt(Instant.now());
                        auditLogService.log(item.getProject(), item, oldSprint, actor, "status", oldStatus.name(), ItemStatus.BACKLOG.name());
                    }
                    auditLogService.log(item.getProject(), item, oldSprint, actor, "sprintId", oldSprint.toString(), null);
                }
            } else if (request.sprintId() != null && !Objects.equals(item.getSprintId(), request.sprintId())) {
                Sprint nextSprint = resolveProjectSprint(item.getProject().getId(), request.sprintId());
                if (nextSprint.getStatus() == SprintStatus.CLOSED) {
                    throw sprintClosedImmutable();
                }
                UUID oldSprint = item.getSprintId();
                item.setSprintId(request.sprintId());
                if (nextSprint.getStatus() == SprintStatus.ACTIVE) {
                    item.setAddedAfterSprintStart(true);
                }
                auditLogService.log(
                        item.getProject(), item, request.sprintId(), actor,
                        "sprintId",
                        oldSprint != null ? oldSprint.toString() : null,
                        request.sprintId().toString()
                );
            }
            if (Boolean.TRUE.equals(request.unassign())) {
                if (item.getAssignee() != null) {
                    UUID oldAssignee = item.getAssignee().getId();
                    item.setAssignee(null);
                    auditLogService.log(
                            item.getProject(), item, item.getSprintId(), actor,
                            "assigneeId", oldAssignee.toString(), null
                    );
                }
            } else if (request.assigneeId() != null) {
                UUID oldAssignee = item.getAssignee() != null ? item.getAssignee().getId() : null;
                if (!Objects.equals(oldAssignee, request.assigneeId())) {
                    User assignee = resolveTeamUser(item.getProject().getTeam().getId(), request.assigneeId());
                    item.setAssignee(assignee);
                    auditLogService.log(
                            item.getProject(), item, item.getSprintId(), actor,
                            "assigneeId",
                            oldAssignee != null ? oldAssignee.toString() : null,
                            assignee.getId().toString()
                    );
                    if (!assignee.getId().equals(actor.getId())) {
                        notificationService.notify(
                                assignee,
                                item.getProject(),
                                NotificationType.ASSIGNED,
                                "Te han asignado la tarea " + item.getItemKey() + ": " + item.getTitle(),
                                "/projects/" + item.getProject().getId() + "/board?item=" + item.getId()
                        );
                    }
                }
            }
        }

        item = backlogItemRepository.saveAndFlush(item);
        realtimeHub.publishToProject(item.getProject().getId(), "board:changed", Map.of("itemId", item.getId().toString(), "action", "updated"));
        return toDetailedResponse(item);
    }

    @Transactional
    public void softDeleteItem(UUID itemId, UUID userId) {
        BacklogItem item = findActiveItemOrThrow(itemId);
        teamAccessGuard.requireProjectRole(item.getProject().getId(), userId, TeamRole.OWNER, TeamRole.PO, TeamRole.SM);
        ensureSprintNotClosed(item.getSprintId());
        item.setDeletedAt(Instant.now());
        backlogItemRepository.saveAndFlush(item);
        realtimeHub.publishToProject(item.getProject().getId(), "board:changed", Map.of("itemId", item.getId().toString(), "action", "deleted"));
    }

    @Transactional
    public BacklogItemResponse restoreItem(UUID itemId, UUID userId) {
        BacklogItem item = backlogItemRepository.findById(itemId)
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "Tarea no encontrada.",
                        "Verifica el identificador de la tarea."
                ));
        teamAccessGuard.requireProjectRole(item.getProject().getId(), userId, TeamRole.OWNER, TeamRole.PO, TeamRole.SM);
        ensureSprintNotClosed(item.getSprintId());
        if (item.getProject().getMethodology() != Methodology.SIMPLE) {
            validateWipLimit(item.getProject(), item, item.getStatus());
        }
        item.setDeletedAt(null);
        item = backlogItemRepository.saveAndFlush(item);
        realtimeHub.publishToProject(item.getProject().getId(), "board:changed", Map.of("itemId", item.getId().toString(), "action", "restored"));
        return toDetailedResponse(item);
    }

    private void ensureSprintNotClosed(UUID sprintId) {
        if (sprintId != null) {
            sprintRepository.findById(sprintId).ifPresent(sprint -> {
                if (sprint.getStatus() == SprintStatus.CLOSED) {
                    throw sprintClosedImmutable();
                }
            });
        }
    }

    private void validateScheduleRange(Instant start, Instant end) {
        if (start != null && end != null && end.isBefore(start)) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    "La fecha de fin programada no puede ser anterior a la fecha de inicio.",
                    "Ajusta las fechas programadas de la tarea."
            );
        }
    }

    @Transactional
    public BacklogItemResponse transitionItem(UUID itemId, UUID userId, TransitionItemRequest request) {
        BacklogItem item = findActiveItemOrThrow(itemId);
        TeamAccessGuard.ProjectContext ctx = teamAccessGuard.requireProjectMembership(item.getProject().getId(), userId);
        Project project = ctx.project();
        TeamRole role = ctx.membership().getRole();
        User actor = ctx.membership().getUser();

        verifyVersionIfProvided(item, request.version());

        if (item.getSprintId() != null) {
            sprintRepository.findById(item.getSprintId()).ifPresent(sprint -> {
                if (sprint.getStatus() == SprintStatus.CLOSED) {
                    throw sprintClosedImmutable();
                }
            });
        }

        ItemStatus from = item.getStatus();
        ItemStatus target = request.targetStatus();

        if (from == target) {
            return toDetailedResponse(item);
        }

        // 1. Validate state transition legality BEFORE role/WIP checks (CA-03)
        if (!isAllowedTransition(project, from, target)) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_TRANSITION",
                    "Transición no permitida de " + from + " a " + target + " en metodología " + project.getMethodology() + ".",
                    project.getMethodology() == Methodology.SIMPLE
                            ? "Usa el flujo TODO -> IN_PROGRESS -> DONE."
                            : "Mueve la tarea paso a paso: TODO -> IN_PROGRESS -> IN_REVIEW -> DONE.",
                    Map.of("from", from.name(), "to", target.name(), "methodology", project.getMethodology().name())
            );
        }

        // 2. Validate RBAC & ApprovalMode
        validateTransitionRole(project, item, actor.getId(), role, from, target);

        // 3. Validate WIP limit for SCRUM / KANBAN (CA-02)
        if (project.getMethodology() != Methodology.SIMPLE) {
            validateWipLimit(project, item, target);
        }

        // 4. Apply transition & timestamps
        Instant now = Instant.now();
        UUID oldSprintId = item.getSprintId();
        item.setStatus(target);
        item.setStatusChangedAt(now);
        if (target == ItemStatus.BACKLOG && oldSprintId != null) {
            item.setSprintId(null);
            item.setAddedAfterSprintStart(false);
            auditLogService.log(project, item, oldSprintId, actor, "sprintId", oldSprintId.toString(), null);
        }
        if (target == ItemStatus.IN_PROGRESS) {
            if (from == ItemStatus.DONE) {
                item.setCompletedAt(null);
            }
            if (item.getStartedAt() == null) {
                item.setStartedAt(now);
            }
        } else if (target == ItemStatus.DONE) {
            if (item.getStartedAt() == null) {
                item.setStartedAt(now);
            }
            item.setCompletedAt(now);
        }

        item = backlogItemRepository.saveAndFlush(item);
        auditLogService.log(project, item, item.getSprintId(), actor, "status", from.name(), target.name());
        emitTransitionNotifications(project, item, actor, from, target);
        if (target == ItemStatus.DONE) {
            notifyUnblockedDependents(project, item, actor);
        }
        realtimeHub.publishToProject(project.getId(), "board:changed", Map.of("itemId", item.getId().toString(), "action", "transitioned", "status", target.name()));
        if (target == ItemStatus.IN_REVIEW || target == ItemStatus.DONE) {
            externalChatWebhookService.sendAsync(
                    project.getChatWebhookUrl(),
                    "[" + project.getName() + "] " + actor.getName() + " movió " + item.getItemKey() + " («" + item.getTitle() + "») a " + target.name()
            );
        }
        return toDetailedResponse(item);
    }

    @Transactional
    public ChecklistItemResponse addChecklistItem(UUID itemId, UUID userId, CreateChecklistItemRequest request) {
        BacklogItem item = findActiveItemOrThrow(itemId);
        teamAccessGuard.requireProjectMembership(item.getProject().getId(), userId);
        ensureSprintNotClosed(item.getSprintId());

        ChecklistItem check = new ChecklistItem();
        check.setItem(item);
        check.setText(request.text().trim());
        check.setIsCompleted(false);
        check.setPosition(request.position() != null
                ? request.position()
                : (int) checklistItemRepository.countByItemId(item.getId()));
        return ChecklistItemResponse.from(checklistItemRepository.save(check));
    }

    @Transactional
    public ChecklistItemResponse updateChecklistItem(UUID checkId, UUID userId, UpdateChecklistItemRequest request) {
        ChecklistItem check = checklistItemRepository.findById(checkId)
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "Ítem de checklist no encontrado.",
                        "Recarga la tarjeta e inténtalo de nuevo."
                ));
        teamAccessGuard.requireProjectMembership(check.getItem().getProject().getId(), userId);
        if (check.getItem().getDeletedAt() != null) {
            throw itemNotFound();
        }
        ensureSprintNotClosed(check.getItem().getSprintId());

        if (request.text() != null) {
            String trimmed = request.text().trim();
            if (trimmed.isEmpty()) {
                throw new BusinessException(
                        HttpStatus.BAD_REQUEST,
                        "VALIDATION_ERROR",
                        "El texto del ítem no puede estar vacío.",
                        "Introduce un texto válido."
                );
            }
            check.setText(trimmed);
        }
        if (request.isCompleted() != null) {
            check.setIsCompleted(request.isCompleted());
        }
        if (request.position() != null) {
            check.setPosition(request.position());
        }
        return ChecklistItemResponse.from(checklistItemRepository.save(check));
    }

    @Transactional
    public void deleteChecklistItem(UUID checkId, UUID userId) {
        ChecklistItem check = checklistItemRepository.findById(checkId)
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "Ítem de checklist no encontrado.",
                        "Puede que ya haya sido eliminado."
                ));
        UUID projectId = check.getItem().getProject().getId();
        UUID itemId = check.getItem().getId();
        teamAccessGuard.requireProjectMembership(projectId, userId);
        if (check.getItem().getDeletedAt() != null) {
            throw itemNotFound();
        }
        ensureSprintNotClosed(check.getItem().getSprintId());
        checklistItemRepository.delete(check);
        realtimeHub.publishToProject(projectId, "board:changed",
                Map.of("itemId", itemId.toString(), "action", "checklist_deleted"));
    }

    @Transactional
    public CommentResponse addComment(UUID itemId, UUID userId, CreateCommentRequest request) {
        BacklogItem item = findActiveItemOrThrow(itemId);
        TeamAccessGuard.ProjectContext ctx = teamAccessGuard.requireProjectMembership(item.getProject().getId(), userId);
        ensureSprintNotClosed(item.getSprintId());
        User author = ctx.membership().getUser();
        Project project = item.getProject();

        TaskComment comment = new TaskComment();
        comment.setItem(item);
        comment.setAuthor(author);
        comment.setContent(request.content().trim());
        comment = taskCommentRepository.save(comment);

        List<TeamMember> members = teamMemberRepository.findByTeamIdWithUser(project.getTeam().getId());
        List<User> mentioned = MentionParser.resolveMentionedUsers(comment.getContent(), members, author.getId());
        for (User target : mentioned) {
            notificationService.notify(
                    target,
                    project,
                    NotificationType.MENTIONED,
                    author.getName() + " te mencionó en " + item.getItemKey() + ": " + item.getTitle(),
                    "/projects/" + project.getId() + "/board?item=" + item.getId()
            );
        }

        realtimeHub.publishToProject(project.getId(), "board:changed", Map.of("itemId", item.getId().toString(), "action", "comment_added"));
        return CommentResponse.from(comment);
    }

    @Transactional
    public CommentResponse updateComment(UUID commentId, UUID userId, CreateCommentRequest request) {
        TaskComment comment = taskCommentRepository.findById(commentId)
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "Comentario no encontrado.",
                        "Recarga la tarea e inténtalo de nuevo."
                ));
        teamAccessGuard.requireProjectMembership(comment.getItem().getProject().getId(), userId);
        if (comment.getItem().getDeletedAt() != null) {
            throw itemNotFound();
        }
        ensureSprintNotClosed(comment.getItem().getSprintId());
        if (!comment.getAuthor().getId().equals(userId)) {
            throw new BusinessException(
                    HttpStatus.FORBIDDEN,
                    "FORBIDDEN_ROLE",
                    "Solo puedes editar tus propios comentarios.",
                    "Pide al autor que edite el comentario."
            );
        }
        comment.setContent(request.content().trim());
        comment.setUpdatedAt(Instant.now());
        comment = taskCommentRepository.save(comment);
        realtimeHub.publishToProject(comment.getItem().getProject().getId(), "board:changed",
                Map.of("itemId", comment.getItem().getId().toString(), "action", "comment_updated"));
        return CommentResponse.from(comment);
    }

    @Transactional
    public void deleteComment(UUID commentId, UUID userId) {
        TaskComment comment = taskCommentRepository.findById(commentId)
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "Comentario no encontrado.",
                        "Puede que ya haya sido eliminado."
                ));
        UUID projectId = comment.getItem().getProject().getId();
        UUID itemId = comment.getItem().getId();
        TeamAccessGuard.ProjectContext ctx = teamAccessGuard.requireProjectMembership(projectId, userId);
        if (comment.getItem().getDeletedAt() != null) {
            throw itemNotFound();
        }
        ensureSprintNotClosed(comment.getItem().getSprintId());
        TeamRole role = ctx.membership().getRole();
        boolean isAuthor = comment.getAuthor().getId().equals(userId);
        boolean isManager = role == TeamRole.OWNER || role == TeamRole.PO || role == TeamRole.SM;
        if (!isAuthor && !isManager) {
            throw new BusinessException(
                    HttpStatus.FORBIDDEN,
                    "FORBIDDEN_ROLE",
                    "Solo el autor o un OWNER/PO/SM puede eliminar este comentario.",
                    "No tienes permisos para eliminar comentarios de otros miembros."
            );
        }
        taskCommentRepository.delete(comment);
        realtimeHub.publishToProject(projectId, "board:changed",
                Map.of("itemId", itemId.toString(), "action", "comment_deleted"));
    }

    private boolean isAllowedTransition(Project project, ItemStatus from, ItemStatus target) {
        if (project.getMethodology() == Methodology.SIMPLE) {
            boolean useReview = Boolean.TRUE.equals(project.getSimpleUseInReview());
            return switch (from) {
                case BACKLOG -> target == ItemStatus.TODO;
                case TODO -> target == ItemStatus.IN_PROGRESS || target == ItemStatus.BACKLOG;
                case IN_PROGRESS -> target == ItemStatus.TODO
                        || target == ItemStatus.DONE
                        || (useReview && target == ItemStatus.IN_REVIEW);
                case IN_REVIEW -> useReview && (target == ItemStatus.IN_PROGRESS || target == ItemStatus.DONE);
                case DONE -> target == ItemStatus.IN_PROGRESS;
            };
        }

        // Standard SCRUM / KANBAN flow
        return switch (from) {
            case BACKLOG -> target == ItemStatus.TODO;
            case TODO -> target == ItemStatus.IN_PROGRESS || target == ItemStatus.BACKLOG;
            case IN_PROGRESS -> target == ItemStatus.TODO || target == ItemStatus.IN_REVIEW;
            case IN_REVIEW -> target == ItemStatus.IN_PROGRESS || target == ItemStatus.DONE;
            case DONE -> target == ItemStatus.IN_PROGRESS;
        };
    }

    private void validateTransitionRole(Project project,
                                        BacklogItem item,
                                        UUID actorId,
                                        TeamRole role,
                                        ItemStatus from,
                                        ItemStatus target) {
        // Reopening from DONE -> IN_PROGRESS
        if (from == ItemStatus.DONE && target == ItemStatus.IN_PROGRESS) {
            if (role == TeamRole.DEV) {
                throw new BusinessException(
                        HttpStatus.FORBIDDEN,
                        "FORBIDDEN_ROLE",
                        "Un DEV no puede reabrir una tarea desde DONE.",
                        "Solicita a un OWNER, PO o SM que reabra la tarea."
                );
            }
            return;
        }

        // Approving into DONE
        if (target == ItemStatus.DONE) {
            if (project.getApprovalMode() == ApprovalMode.PEER_REVIEW) {
                if (item.getAssignee() != null && actorId.equals(item.getAssignee().getId())) {
                    throw new BusinessException(
                            HttpStatus.FORBIDDEN,
                            "FORBIDDEN_ROLE",
                            "En modo PEER_REVIEW no puedes aprobar tu propia tarea.",
                            "Pide a otro miembro del equipo que revise y apruebe esta tarea."
                    );
                }
                return;
            }
            // PO_SM mode
            if (role == TeamRole.DEV) {
                throw new BusinessException(
                        HttpStatus.FORBIDDEN,
                        "FORBIDDEN_ROLE",
                        "Solo OWNER, PO o SM pueden aprobar tareas hacia DONE en modo PO_SM.",
                        "Solicita revisión a un OWNER, PO o SM, o cambia el proyecto a PEER_REVIEW."
                );
            }
            return;
        }

        // Moving BACKLOG -> TODO
        if (from == ItemStatus.BACKLOG && target == ItemStatus.TODO) {
            if (role == TeamRole.DEV) {
                throw new BusinessException(
                        HttpStatus.FORBIDDEN,
                        "FORBIDDEN_ROLE",
                        "Un DEV no puede priorizar tareas de BACKLOG a TODO.",
                        "Solicita a un OWNER, PO o SM que mueva la tarea a TODO."
                );
            }
            return;
        }

        // Moving TODO -> BACKLOG
        if (from == ItemStatus.TODO && target == ItemStatus.BACKLOG) {
            if (role == TeamRole.DEV) {
                throw new BusinessException(
                        HttpStatus.FORBIDDEN,
                        "FORBIDDEN_ROLE",
                        "Un DEV no puede devolver tareas al Backlog.",
                        "Solicita a un OWNER, PO o SM que devuelva la tarea al Backlog."
                );
            }
            if (item.getSprintId() != null) {
                sprintRepository.findById(item.getSprintId()).ifPresent(sprint -> {
                    if (sprint.getStatus() == SprintStatus.ACTIVE) {
                        throw new BusinessException(
                                HttpStatus.CONFLICT,
                                "CANNOT_UNASSIGN_ACTIVE_SPRINT",
                                "No se puede devolver al Backlog una tarea de un sprint activo.",
                                "Cierra el sprint con carry-over al Backlog."
                        );
                    }
                });
            }
            return;
        }

        // Moving TODO <-> IN_PROGRESS <-> IN_REVIEW
        if (role == TeamRole.PO) {
            throw new BusinessException(
                    HttpStatus.FORBIDDEN,
                    "FORBIDDEN_ROLE",
                    "Un PO no puede mover tareas en ejecución (TODO/IN_PROGRESS/IN_REVIEW).",
                    "Solo OWNER, SM o DEV pueden mover tareas entre columnas de ejecución."
            );
        }
    }

    private void validateWipLimit(Project project, BacklogItem item, ItemStatus target) {
        int limit;
        if (target == ItemStatus.IN_PROGRESS) {
            limit = project.getWipInProgressLimit();
        } else if (target == ItemStatus.IN_REVIEW) {
            limit = project.getWipReviewLimit();
        } else {
            return;
        }

        // Serialize concurrent WIP checks on the project row
        projectRepository.findByIdForUpdate(project.getId());

        long current = (project.getMethodology() == Methodology.SCRUM && item.getSprintId() != null)
                ? backlogItemRepository.countByProjectIdAndSprintIdAndStatusAndDeletedAtIsNull(
                project.getId(), item.getSprintId(), target)
                : backlogItemRepository.countByProjectIdAndStatusAndDeletedAtIsNull(
                project.getId(), target);

        if (current >= limit) {
            String columnLabel = target == ItemStatus.IN_PROGRESS ? "In Progress" : "In Review";
            String hint = target == ItemStatus.IN_PROGRESS
                    ? "Mueve una tarea a In Review o pide al SM ampliar el límite en Ajustes."
                    : "Revisa y aprueba una tarea en In Review o pide al SM ampliar el límite en Ajustes.";
            throw new BusinessException(
                    HttpStatus.CONFLICT,
                    "WIP_LIMIT_EXCEEDED",
                    "Límite WIP alcanzado en " + columnLabel + " (" + current + "/" + limit + ").",
                    hint,
                    Map.of("column", target.name(), "current", current, "limit", limit)
            );
        }
    }

    private void validateStoryPoints(Integer storyPoints) {
        if (storyPoints != null && !VALID_STORY_POINTS.contains(storyPoints)) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    "storyPoints debe ser un valor de Fibonacci válido: 1, 2, 3, 5, 8 o 13.",
                    "Selecciona una estimación en {1, 2, 3, 5, 8, 13}.",
                    Map.of("storyPoints", storyPoints)
            );
        }
    }

    private void verifyVersionIfProvided(BacklogItem item, Integer version) {
        if (version != null && !Objects.equals(item.getVersion(), version)) {
            throw new BusinessException(
                    HttpStatus.CONFLICT,
                    "CONCURRENT_MODIFICATION",
                    "El recurso ha sido modificado de forma concurrente.",
                    "Otra actualización modificó esta tarea al mismo tiempo. Recarga la tarjeta e inténtalo de nuevo.",
                    Map.of("expectedVersion", version, "currentVersion", item.getVersion())
            );
        }
    }

    private User resolveTeamUser(UUID teamId, UUID targetUserId) {
        TeamMember member = teamMemberRepository.findByTeamIdAndUserId(teamId, targetUserId)
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.BAD_REQUEST,
                        "VALIDATION_ERROR",
                        "El usuario asignado no pertenece a este equipo.",
                        "Asigna la tarea a un miembro activo del equipo."
                ));
        return member.getUser();
    }

    private void emitTransitionNotifications(Project project, BacklogItem item, User actor, ItemStatus from, ItemStatus target) {
        String url = "/projects/" + project.getId() + "/board?item=" + item.getId();
        if (target == ItemStatus.IN_REVIEW) {
            List<TeamMember> members = teamMemberRepository.findByTeamIdWithUser(project.getTeam().getId());
            UUID assigneeId = item.getAssignee() != null ? item.getAssignee().getId() : null;
            for (TeamMember member : members) {
                UUID memberUserId = member.getUser().getId();
                if (memberUserId.equals(actor.getId())) {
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
                if (isReviewer) {
                    notificationService.notify(
                            member.getUser(),
                            project,
                            NotificationType.REVIEW_REQUESTED,
                            "La tarea " + item.getItemKey() + " está lista para revisión: " + item.getTitle(),
                            url
                    );
                }
            }
        } else if (from == ItemStatus.IN_REVIEW && target == ItemStatus.IN_PROGRESS) {
            if (item.getAssignee() != null && !item.getAssignee().getId().equals(actor.getId())) {
                notificationService.notify(
                        item.getAssignee(),
                        project,
                        NotificationType.CHANGES_REQUESTED,
                        "Se han solicitado cambios en " + item.getItemKey() + ": " + item.getTitle(),
                        url
                );
            }
        }
    }

    private Sprint resolveProjectSprint(UUID projectId, UUID sprintId) {
        return sprintRepository.findById(sprintId)
                .filter(s -> s.getProject().getId().equals(projectId))
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "Sprint no encontrado en este proyecto.",
                        "Verifica el identificador del sprint."
                ));
    }

    private BusinessException sprintClosedImmutable() {
        return new BusinessException(
                HttpStatus.CONFLICT,
                "SPRINT_CLOSED_IMMUTABLE",
                "Un sprint cerrado es inmutable y sus tareas no pueden modificarse.",
                "Crea un nuevo sprint PLANNED o trabaja en el sprint activo."
        );
    }

    private BusinessException itemNotFound() {
        return new BusinessException(
                HttpStatus.NOT_FOUND,
                "RESOURCE_NOT_FOUND",
                "Tarea no encontrada o eliminada.",
                "Recarga el tablero para actualizar la vista."
        );
    }

    private BacklogItem findActiveItemOrThrow(UUID itemId) {
        return backlogItemRepository.findByIdAndDeletedAtIsNull(itemId)
                .orElseThrow(this::itemNotFound);
    }

    @Transactional
    public BacklogItemResponse addDependency(UUID itemId, UUID dependsOnItemId, UUID userId) {
        if (itemId.equals(dependsOnItemId)) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    "Una tarea no puede depender de sí misma.",
                    "Selecciona otra tarea del mismo proyecto."
            );
        }
        BacklogItem item = findActiveItemOrThrow(itemId);
        TeamAccessGuard.ProjectContext ctx = teamAccessGuard.requireProjectMembership(item.getProject().getId(), userId);
        ensureSprintNotClosed(item.getSprintId());
        BacklogItem dependsOn = findActiveItemOrThrow(dependsOnItemId);

        if (!item.getProject().getId().equals(dependsOn.getProject().getId())) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    "Ambas tareas deben pertenecer al mismo proyecto.",
                    "Elige una tarea de este proyecto como dependencia."
            );
        }

        if (itemDependencyRepository.existsByItemIdAndDependsOnId(itemId, dependsOnItemId)) {
            return toDetailedResponse(item);
        }

        if (wouldCreateCycle(item.getProject().getId(), itemId, dependsOnItemId)) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "DEPENDENCY_CYCLE",
                    "Añadir esta dependencia crearía un ciclo circular.",
                    "Revisa la cadena de bloqueos antes de vincular estas tareas."
            );
        }

        ItemDependency dep = new ItemDependency();
        dep.setItem(item);
        dep.setDependsOn(dependsOn);
        dep.setCreatedAt(Instant.now());
        itemDependencyRepository.saveAndFlush(dep);

        auditLogService.log(
                item.getProject(), item, item.getSprintId(), ctx.membership().getUser(),
                "dependency", null, "Bloqueada por " + dependsOn.getItemKey()
        );
        realtimeHub.publishToProject(item.getProject().getId(), "board:changed",
                Map.of("itemId", item.getId().toString(), "action", "dependency_added"));
        return toDetailedResponse(item);
    }

    @Transactional
    public BacklogItemResponse removeDependency(UUID itemId, UUID dependsOnItemId, UUID userId) {
        BacklogItem item = findActiveItemOrThrow(itemId);
        TeamAccessGuard.ProjectContext ctx = teamAccessGuard.requireProjectMembership(item.getProject().getId(), userId);
        ensureSprintNotClosed(item.getSprintId());
        if (itemDependencyRepository.existsByItemIdAndDependsOnId(itemId, dependsOnItemId)) {
            String key = backlogItemRepository.findById(dependsOnItemId)
                    .map(BacklogItem::getItemKey)
                    .orElse(dependsOnItemId.toString());
            itemDependencyRepository.deleteByItemIdAndDependsOnId(itemId, dependsOnItemId);
            auditLogService.log(
                    item.getProject(), item, item.getSprintId(), ctx.membership().getUser(),
                    "dependency", "Bloqueada por " + key, null
            );
            realtimeHub.publishToProject(item.getProject().getId(), "board:changed",
                    Map.of("itemId", item.getId().toString(), "action", "dependency_removed"));
        }
        return toDetailedResponse(item);
    }

    private boolean wouldCreateCycle(UUID projectId, UUID itemId, UUID newDependsOnId) {
        Map<UUID, List<UUID>> adj = new HashMap<>();
        for (ItemDependency d : itemDependencyRepository.findAllByProjectId(projectId)) {
            adj.computeIfAbsent(d.getItem().getId(), ignored -> new ArrayList<>()).add(d.getDependsOn().getId());
        }
        Deque<UUID> queue = new ArrayDeque<>();
        Set<UUID> visited = new HashSet<>();
        queue.add(newDependsOnId);
        visited.add(newDependsOnId);
        while (!queue.isEmpty()) {
            UUID curr = queue.poll();
            if (curr.equals(itemId)) {
                return true;
            }
            for (UUID next : adj.getOrDefault(curr, List.of())) {
                if (visited.add(next)) {
                    queue.add(next);
                }
            }
        }
        return false;
    }

    private void notifyUnblockedDependents(Project project, BacklogItem completedBlocker, User actor) {
        List<ItemDependency> dependents = itemDependencyRepository.findByDependsOnIdWithItem(completedBlocker.getId());
        for (ItemDependency depLink : dependents) {
            BacklogItem depItem = depLink.getItem();
            if (depItem.getDeletedAt() != null || depItem.getStatus() == ItemStatus.DONE) {
                continue;
            }
            boolean stillBlocked = itemDependencyRepository.findByItemIdWithDependsOn(depItem.getId())
                    .stream()
                    .map(ItemDependency::getDependsOn)
                    .anyMatch(b -> b.getDeletedAt() == null && !b.getId().equals(completedBlocker.getId()) && b.getStatus() != ItemStatus.DONE);
            if (!stillBlocked && depItem.getAssignee() != null && !depItem.getAssignee().getId().equals(actor.getId())) {
                notificationService.notify(
                        depItem.getAssignee(),
                        project,
                        NotificationType.DEPENDENCY_UNBLOCKED,
                        "La tarea " + depItem.getItemKey() + " ha quedado desbloqueada al completarse " + completedBlocker.getItemKey() + ".",
                        "/projects/" + project.getId() + "/board?item=" + depItem.getId()
                );
            }
        }
    }

    private BacklogItemResponse toDetailedResponse(BacklogItem item) {
        List<ChecklistItemResponse> checklist = checklistItemRepository.findByItemIdOrderByPositionAsc(item.getId())
                .stream()
                .map(ChecklistItemResponse::from)
                .toList();
        long completed = checklist.stream().filter(c -> Boolean.TRUE.equals(c.isCompleted())).count();
        List<CommentResponse> comments = taskCommentRepository.findByItemIdWithAuthorOrderByCreatedAtAsc(item.getId())
                .stream()
                .map(CommentResponse::from)
                .toList();
        List<GitHubCommitLink> links = commitLinkRepository.findByItemIdOrderByCreatedAtDesc(item.getId());
        String latestCommitUrl = resolveLatestCommitUrl(links);
        boolean hasSuggested = hasSuggestedCommit(links);
        UUID latestSuggestedId = resolveLatestSuggestedCommitLinkId(links);
        List<GitHubCommitLinkResponse> linkDtos = links.stream()
                .map(GitHubCommitLinkResponse::from)
                .toList();
        List<AttachmentResponse> attachments = attachmentRepository
                .findByItemIdWithUploaderOrderByCreatedAtDesc(item.getId())
                .stream()
                .map(AttachmentResponse::from)
                .toList();
        List<ItemDependencySummary> blockedBy = itemDependencyRepository.findByItemIdWithDependsOn(item.getId())
                .stream()
                .map(ItemDependency::getDependsOn)
                .filter(d -> d.getDeletedAt() == null)
                .map(ItemDependencySummary::from)
                .toList();
        List<ItemDependencySummary> blocks = itemDependencyRepository.findByDependsOnIdWithItem(item.getId())
                .stream()
                .map(ItemDependency::getItem)
                .filter(d -> d.getDeletedAt() == null)
                .map(ItemDependencySummary::from)
                .toList();
        long openBlockers = blockedBy.stream().filter(b -> b.status() != ItemStatus.DONE).count();
        return BacklogItemResponse.from(
                item,
                checklist.size(),
                completed,
                checklist,
                comments,
                latestCommitUrl,
                hasSuggested,
                latestSuggestedId,
                linkDtos,
                attachments.size(),
                attachments,
                blockedBy,
                blocks,
                openBlockers
        );
    }

    private String resolveLatestCommitUrl(List<GitHubCommitLink> links) {
        for (GitHubCommitLink link : links) {
            if (link.getStatus() == CommitLinkStatus.LINKED) {
                String url = link.getEffectiveUrl();
                if (url != null && !url.isBlank()) {
                    return url;
                }
            }
        }
        return null;
    }

    private boolean hasSuggestedCommit(List<GitHubCommitLink> links) {
        for (GitHubCommitLink link : links) {
            if (link.getStatus() == CommitLinkStatus.SUGGESTED) {
                return true;
            }
        }
        return false;
    }

    private UUID resolveLatestSuggestedCommitLinkId(List<GitHubCommitLink> links) {
        for (GitHubCommitLink link : links) {
            if (link.getStatus() == CommitLinkStatus.SUGGESTED) {
                return link.getId();
            }
        }
        return null;
    }
}
