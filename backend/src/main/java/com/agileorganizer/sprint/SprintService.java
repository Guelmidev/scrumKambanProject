package com.agileorganizer.sprint;

import com.agileorganizer.audit.AuditLogService;
import com.agileorganizer.calendar.CalendarService;
import com.agileorganizer.exception.BusinessException;
import com.agileorganizer.item.BacklogItem;
import com.agileorganizer.item.BacklogItemRepository;
import com.agileorganizer.item.ItemStatus;
import com.agileorganizer.item.ItemType;
import com.agileorganizer.item.Priority;
import com.agileorganizer.project.Project;
import com.agileorganizer.project.ProjectRepository;
import com.agileorganizer.security.TeamAccessGuard;
import com.agileorganizer.sprint.dto.*;
import com.agileorganizer.team.TeamRole;
import com.agileorganizer.user.User;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;

@Service
public class SprintService {

    private static final Set<Integer> VALID_STORY_POINTS = Set.of(1, 2, 3, 5, 8, 13);

    private final SprintRepository sprintRepository;
    private final RetrospectiveNoteRepository retrospectiveNoteRepository;
    private final BacklogItemRepository backlogItemRepository;
    private final ProjectRepository projectRepository;
    private final TeamAccessGuard teamAccessGuard;
    private final AuditLogService auditLogService;
    private final CalendarService calendarService;

    public SprintService(SprintRepository sprintRepository,
                         RetrospectiveNoteRepository retrospectiveNoteRepository,
                         BacklogItemRepository backlogItemRepository,
                         ProjectRepository projectRepository,
                         TeamAccessGuard teamAccessGuard,
                         AuditLogService auditLogService,
                         CalendarService calendarService) {
        this.sprintRepository = sprintRepository;
        this.retrospectiveNoteRepository = retrospectiveNoteRepository;
        this.backlogItemRepository = backlogItemRepository;
        this.projectRepository = projectRepository;
        this.teamAccessGuard = teamAccessGuard;
        this.auditLogService = auditLogService;
        this.calendarService = calendarService;
    }

    @Transactional(readOnly = true)
    public List<SprintResponse> listSprints(UUID projectId, UUID userId) {
        teamAccessGuard.requireProjectMembership(projectId, userId);
        return sprintRepository.findByProjectIdOrderByStartDateDesc(projectId)
                .stream()
                .map(SprintResponse::from)
                .toList();
    }

    @Transactional
    public SprintResponse createSprint(UUID projectId, UUID userId, CreateSprintRequest request) {
        TeamAccessGuard.ProjectContext ctx = teamAccessGuard.requireProjectRole(
                projectId, userId, TeamRole.OWNER, TeamRole.SM);

        Sprint sprint = new Sprint();
        sprint.setProject(ctx.project());
        sprint.setName(request.name().trim());
        sprint.setGoal(request.goal() != null ? request.goal().trim() : null);
        sprint.setStartDate(request.startDate());
        sprint.setEndDate(request.endDate());
        sprint.setStatus(SprintStatus.PLANNED);
        sprint.setInitialCommittedPoints(0);

        return SprintResponse.from(sprintRepository.save(sprint));
    }

    @Transactional
    public SprintResponse updateSprint(UUID sprintId, UUID userId, UpdateSprintRequest request) {
        Sprint sprint = findSprintOrThrow(sprintId);
        teamAccessGuard.requireProjectRole(sprint.getProject().getId(), userId, TeamRole.OWNER, TeamRole.SM);

        if (sprint.getStatus() == SprintStatus.CLOSED) {
            throw new BusinessException(
                    HttpStatus.CONFLICT,
                    "SPRINT_CLOSED_IMMUTABLE",
                    "Un sprint cerrado es inmutable y no puede modificarse.",
                    "Crea un nuevo sprint planificado para la siguiente iteración."
            );
        }

        if (request.name() != null) {
            String trimmedName = request.name().trim();
            if (trimmedName.isEmpty()) {
                throw new BusinessException(
                        HttpStatus.BAD_REQUEST,
                        "VALIDATION_ERROR",
                        "El nombre del sprint no puede estar vacío.",
                        "Introduce un nombre válido para el sprint."
                );
            }
            sprint.setName(trimmedName);
        }
        if (request.goal() != null) {
            String trimmedGoal = request.goal().trim();
            if (sprint.getStatus() == SprintStatus.ACTIVE && trimmedGoal.isEmpty()) {
                throw new BusinessException(
                        HttpStatus.BAD_REQUEST,
                        "VALIDATION_ERROR",
                        "El objetivo de un sprint activo no puede quedar vacío.",
                        "Mantén un objetivo claro para el sprint en curso."
                );
            }
            sprint.setGoal(trimmedGoal.isEmpty() ? null : trimmedGoal);
        }
        if (sprint.getStatus() == SprintStatus.ACTIVE) {
            if ((request.startDate() != null && !request.startDate().equals(sprint.getStartDate()))
                    || (request.endDate() != null && !request.endDate().equals(sprint.getEndDate()))) {
                throw new BusinessException(
                        HttpStatus.CONFLICT,
                        "SPRINT_ACTIVE_DATES_IMMUTABLE",
                        "Las fechas de un sprint activo no pueden modificarse.",
                        "Ajusta la planificación en el próximo sprint o cierra el sprint actual."
                );
            }
        } else {
            if (request.startDate() != null) {
                sprint.setStartDate(request.startDate());
            }
            if (request.endDate() != null) {
                sprint.setEndDate(request.endDate());
            }
        }
        if (sprint.getStartDate() != null && sprint.getEndDate() != null
                && !sprint.getEndDate().isAfter(sprint.getStartDate())) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    "La fecha de fin debe ser posterior a la fecha de inicio.",
                    "Ajusta las fechas del sprint para que el fin sea posterior al inicio."
            );
        }

        return SprintResponse.from(sprintRepository.saveAndFlush(sprint));
    }

    @Transactional
    public void deleteSprint(UUID sprintId, UUID userId) {
        Sprint sprint = findSprintOrThrow(sprintId);
        TeamAccessGuard.ProjectContext ctx = teamAccessGuard.requireProjectRole(
                sprint.getProject().getId(), userId, TeamRole.OWNER, TeamRole.SM);

        if (sprint.getStatus() != SprintStatus.PLANNED) {
            throw new BusinessException(
                    HttpStatus.CONFLICT,
                    "INVALID_TRANSITION",
                    "Solo se pueden eliminar sprints en estado Planificado.",
                    "Cierra el sprint si está activo o mantén el histórico si ya está cerrado."
            );
        }

        List<BacklogItem> sprintItems = backlogItemRepository.findByProjectIdAndSprintId(
                ctx.project().getId(), sprint.getId());
        Instant now = Instant.now();
        for (BacklogItem item : sprintItems) {
            item.setSprintId(null);
            item.setAddedAfterSprintStart(false);
            if (item.getDeletedAt() == null && item.getStatus() != ItemStatus.BACKLOG) {
                item.setStatus(ItemStatus.BACKLOG);
                item.setStatusChangedAt(now);
            }
            backlogItemRepository.save(item);
        }
        sprintRepository.delete(sprint);
    }

    @Transactional
    public SprintResponse startSprint(UUID sprintId, UUID userId) {
        Sprint sprint = findSprintOrThrow(sprintId);
        TeamAccessGuard.ProjectContext ctx = teamAccessGuard.requireProjectRole(
                sprint.getProject().getId(), userId, TeamRole.OWNER, TeamRole.SM);
        Project project = ctx.project();
        User actor = ctx.membership().getUser();

        if (sprint.getStatus() == SprintStatus.CLOSED) {
            throw new BusinessException(
                    HttpStatus.CONFLICT,
                    "SPRINT_CLOSED_IMMUTABLE",
                    "Un sprint cerrado es inmutable y no puede reiniciarse.",
                    "Crea un nuevo sprint PLANNED para planificar la siguiente iteración."
            );
        }

        if (sprint.getStatus() == SprintStatus.ACTIVE
                || sprintRepository.existsByProjectIdAndStatus(project.getId(), SprintStatus.ACTIVE)) {
            throw new BusinessException(
                    HttpStatus.CONFLICT,
                    "ACTIVE_SPRINT_EXISTS",
                    "Ya existe un sprint ACTIVE en este proyecto.",
                    "Cierra el sprint activo actual antes de iniciar uno nuevo."
            );
        }

        List<String> violations = new ArrayList<>();
        if (sprint.getGoal() == null || sprint.getGoal().isBlank()) {
            violations.add("El sprint debe tener un objetivo (goal) no vacío.");
        }
        if (sprint.getStartDate() == null || sprint.getEndDate() == null
                || !sprint.getEndDate().isAfter(sprint.getStartDate())) {
            violations.add("La fecha de fin (endDate) debe ser posterior a la fecha de inicio (startDate).");
        }

        List<BacklogItem> items = backlogItemRepository.findByProjectIdAndSprintIdAndDeletedAtIsNull(
                project.getId(), sprint.getId());
        if (items.isEmpty()) {
            violations.add("El sprint debe contener al menos una tarea activa.");
        } else {
            List<String> unestimated = items.stream()
                    .filter(i -> i.getStoryPoints() == null || !VALID_STORY_POINTS.contains(i.getStoryPoints()))
                    .map(BacklogItem::getItemKey)
                    .toList();
            if (!unestimated.isEmpty()) {
                violations.add("Todas las tareas deben tener estimación Fibonacci válida (1,2,3,5,8,13). Sin estimar: "
                        + String.join(", ", unestimated));
            }
        }

        if (!violations.isEmpty()) {
            throw new BusinessException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "SPRINT_INVALID_START",
                    "No se puede iniciar el sprint: " + String.join(" ", violations),
                    "Completa el objetivo, verifica las fechas, asigna al menos una tarea y estima todas con puntos Fibonacci antes de iniciar.",
                    Map.of("violations", violations)
            );
        }

        int committedPoints = items.stream()
                .mapToInt(BacklogItem::getStoryPoints)
                .sum();

        sprint.setInitialCommittedPoints(committedPoints);
        sprint.setStartedAt(Instant.now());
        sprint.setStatus(SprintStatus.ACTIVE);
        sprint = sprintRepository.saveAndFlush(sprint);

        auditLogService.log(project, null, sprint.getId(), actor, "sprintStatus", "PLANNED", "ACTIVE");
        calendarService.createSprintCeremonies(project, sprint, actor);

        return SprintResponse.from(sprint);
    }

    @Transactional
    public SprintResponse closeSprint(UUID sprintId, UUID userId, CloseSprintRequest request) {
        Sprint sprint = findSprintOrThrow(sprintId);
        TeamAccessGuard.ProjectContext ctx = teamAccessGuard.requireProjectRole(
                sprint.getProject().getId(), userId, TeamRole.OWNER, TeamRole.SM);
        Project project = ctx.project();
        User actor = ctx.membership().getUser();

        if (sprint.getStatus() == SprintStatus.CLOSED) {
            throw new BusinessException(
                    HttpStatus.CONFLICT,
                    "SPRINT_CLOSED_IMMUTABLE",
                    "Este sprint ya está cerrado y es inmutable.",
                    "No se puede volver a cerrar ni modificar un sprint CLOSED."
            );
        }
        if (sprint.getStatus() != SprintStatus.ACTIVE) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_TRANSITION",
                    "Solo se puede cerrar un sprint en estado ACTIVE.",
                    "Inicia primero el sprint antes de intentar cerrarlo.",
                    Map.of("currentStatus", sprint.getStatus().name())
            );
        }

        List<BacklogItem> incomplete = backlogItemRepository
                .findByProjectIdAndSprintIdAndDeletedAtIsNull(project.getId(), sprint.getId())
                .stream()
                .filter(i -> i.getStatus() != ItemStatus.DONE)
                .toList();

        if (!incomplete.isEmpty()) {
            CarryOverTarget target = request != null ? request.carryOverTarget() : null;
            if (target == null) {
                throw new BusinessException(
                        HttpStatus.BAD_REQUEST,
                        "INVALID_CARRY_OVER",
                        "Hay " + incomplete.size() + " tarea(s) sin completar; debes elegir destino de carry-over (BACKLOG o SPRINT).",
                        "Indica carryOverTarget='BACKLOG' o carryOverTarget='SPRINT' con un nextSprintId en estado PLANNED.",
                        Map.of("incompleteCount", incomplete.size())
                );
            }

            if (target == CarryOverTarget.BACKLOG) {
                for (BacklogItem item : incomplete) {
                    UUID oldSprint = item.getSprintId();
                    ItemStatus oldStatus = item.getStatus();
                    item.setSprintId(null);
                    item.setStatus(ItemStatus.BACKLOG);
                    if (oldStatus != ItemStatus.BACKLOG) {
                        item.setStatusChangedAt(Instant.now());
                    }
                    item.setAddedAfterSprintStart(false);
                    backlogItemRepository.save(item);
                    auditLogService.log(project, item, oldSprint, actor, "sprintId",
                            oldSprint != null ? oldSprint.toString() : null, null);
                    if (oldStatus != ItemStatus.BACKLOG) {
                        auditLogService.log(project, item, oldSprint, actor, "status",
                                oldStatus.name(), ItemStatus.BACKLOG.name());
                    }
                }
            } else {
                UUID nextSprintId = request.nextSprintId();
                if (nextSprintId == null || nextSprintId.equals(sprint.getId())) {
                    throw new BusinessException(
                            HttpStatus.BAD_REQUEST,
                            "INVALID_CARRY_OVER",
                            "Debes indicar un nextSprintId válido y distinto al sprint actual.",
                            "Selecciona un sprint en estado PLANNED del mismo proyecto o elige BACKLOG."
                    );
                }
                Sprint nextSprint = sprintRepository.findById(nextSprintId)
                        .filter(s -> s.getProject().getId().equals(project.getId()))
                        .orElseThrow(() -> new BusinessException(
                                HttpStatus.BAD_REQUEST,
                                "INVALID_CARRY_OVER",
                                "El sprint de destino no existe o no pertenece a este proyecto.",
                                "Selecciona un sprint PLANNED del mismo proyecto."
                        ));
                if (nextSprint.getStatus() != SprintStatus.PLANNED) {
                    throw new BusinessException(
                            HttpStatus.BAD_REQUEST,
                            "INVALID_CARRY_OVER",
                            "El sprint de destino debe estar en estado PLANNED.",
                            "Crea o selecciona un sprint PLANNED antes de mover las tareas pendientes.",
                            Map.of("nextSprintStatus", nextSprint.getStatus().name())
                    );
                }
                for (BacklogItem item : incomplete) {
                    UUID oldSprint = item.getSprintId();
                    ItemStatus oldStatus = item.getStatus();
                    item.setSprintId(nextSprint.getId());
                    item.setAddedAfterSprintStart(false);
                    if (item.getStatus() != ItemStatus.TODO) {
                        item.setStatus(ItemStatus.TODO);
                        item.setStatusChangedAt(Instant.now());
                    }
                    backlogItemRepository.save(item);
                    auditLogService.log(project, item, oldSprint, actor, "sprintId",
                            oldSprint != null ? oldSprint.toString() : null, nextSprint.getId().toString());
                    if (oldStatus != ItemStatus.TODO) {
                        auditLogService.log(project, item, nextSprint.getId(), actor, "status",
                                oldStatus.name(), ItemStatus.TODO.name());
                    }
                }
            }
        }

        sprint.setStatus(SprintStatus.CLOSED);
        sprint.setClosedAt(Instant.now());
        sprint = sprintRepository.saveAndFlush(sprint);

        auditLogService.log(project, null, sprint.getId(), actor, "sprintStatus", "ACTIVE", "CLOSED");
        return SprintResponse.from(sprint);
    }

    @Transactional(readOnly = true)
    public List<RetroNoteResponse> listRetroNotes(UUID sprintId, UUID userId) {
        Sprint sprint = findSprintOrThrow(sprintId);
        teamAccessGuard.requireProjectMembership(sprint.getProject().getId(), userId);
        List<RetrospectiveNote> notes = retrospectiveNoteRepository.findBySprintIdWithOwnerOrderByCreatedAtAsc(sprintId);
        Set<UUID> itemIds = new HashSet<>();
        for (RetrospectiveNote n : notes) {
            if (n.getConvertedItemId() != null) {
                itemIds.add(n.getConvertedItemId());
            }
        }
        Map<UUID, String> keysById = new HashMap<>();
        if (!itemIds.isEmpty()) {
            for (BacklogItem bi : backlogItemRepository.findAllById(itemIds)) {
                keysById.put(bi.getId(), bi.getItemKey());
            }
        }
        return notes.stream()
                .map(n -> RetroNoteResponse.from(n, n.getConvertedItemId() != null ? keysById.get(n.getConvertedItemId()) : null))
                .toList();
    }

    @Transactional
    public RetroNoteResponse addRetroNote(UUID sprintId, UUID userId, CreateRetroNoteRequest request) {
        Sprint sprint = findSprintOrThrow(sprintId);
        TeamAccessGuard.ProjectContext ctx = teamAccessGuard.requireProjectMembership(
                sprint.getProject().getId(), userId);

        RetrospectiveNote note = new RetrospectiveNote();
        note.setSprint(sprint);
        note.setCategory(request.category());
        note.setContent(request.content().trim());
        note.setOwner(ctx.membership().getUser());
        note.setCreatedAt(Instant.now());
        return RetroNoteResponse.from(retrospectiveNoteRepository.save(note));
    }

    @Transactional
    public RetroNoteResponse convertRetroNoteToItem(UUID sprintId, UUID noteId, UUID userId) {
        Sprint sprint = findSprintOrThrow(sprintId);
        TeamAccessGuard.ProjectContext ctx = teamAccessGuard.requireProjectRole(
                sprint.getProject().getId(), userId, TeamRole.OWNER, TeamRole.PO, TeamRole.SM);
        Project project = ctx.project();
        User actor = ctx.membership().getUser();

        RetrospectiveNote note = retrospectiveNoteRepository.findByIdForUpdate(noteId)
                .filter(n -> n.getSprint().getId().equals(sprintId))
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "Nota de retrospectiva no encontrada en este sprint.",
                        "Recarga la página e inténtalo de nuevo."
                ));

        if (note.getCategory() != RetroCategory.ACTION_ITEM) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    "Solo las notas de tipo ACTION_ITEM se pueden convertir en tareas.",
                    "Añade una nota en la columna Acciones para convertirla en tarea."
            );
        }

        if (note.getConvertedItemId() != null) {
            String existingKey = backlogItemRepository.findById(note.getConvertedItemId())
                    .map(BacklogItem::getItemKey)
                    .orElse(null);
            return RetroNoteResponse.from(note, existingKey);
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

        String title = note.getContent().trim();
        if (title.length() > 200) {
            title = title.substring(0, 197) + "...";
        }

        Instant now = Instant.now();
        BacklogItem item = new BacklogItem();
        item.setProject(project);
        item.setSprintId(null);
        item.setItemKey(project.getProjectKey() + "-" + nextSeq);
        item.setTitle(title);
        item.setDescription("Creada automáticamente desde la retrospectiva del sprint **" + sprint.getName() + "**.\n\n> " + note.getContent());
        item.setType(ItemType.TASK);
        item.setStatus(ItemStatus.BACKLOG);
        item.setPriority(Priority.MEDIUM);
        item.setPosition(0);
        item.setStatusChangedAt(now);
        item = backlogItemRepository.saveAndFlush(item);

        note.setConvertedItemId(item.getId());
        note = retrospectiveNoteRepository.saveAndFlush(note);

        auditLogService.log(project, item, null, actor, "status", null, ItemStatus.BACKLOG.name());
        return RetroNoteResponse.from(note, item.getItemKey());
    }

    private Sprint findSprintOrThrow(UUID sprintId) {
        return sprintRepository.findById(sprintId)
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "Sprint no encontrado.",
                        "Verifica el identificador del sprint."
                ));
    }
}
