package com.agileorganizer.calendar;

import com.agileorganizer.calendar.dto.*;
import com.agileorganizer.exception.BusinessException;
import com.agileorganizer.github.CommitLinkStatus;
import com.agileorganizer.github.GitHubCommitLink;
import com.agileorganizer.github.GitHubCommitLinkRepository;
import com.agileorganizer.item.BacklogItem;
import com.agileorganizer.item.BacklogItemRepository;
import com.agileorganizer.item.ItemType;
import com.agileorganizer.project.Project;
import com.agileorganizer.security.TeamAccessGuard;
import com.agileorganizer.sprint.Sprint;
import com.agileorganizer.sprint.SprintRepository;
import com.agileorganizer.sprint.SprintStatus;
import com.agileorganizer.user.User;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.*;

@Service
public class CalendarService {

    public static final String EVENT_COLOR = "#714B67";
    public static final String COLOR_BLOCKED = "#DC2626";
    public static final String COLOR_STORY = "#2563EB";
    public static final String COLOR_BUG = "#D97706";
    public static final String COLOR_TASK = "#64748B";

    private final CalendarEventRepository calendarEventRepository;
    private final CalendarRecurrenceExpander recurrenceExpander;
    private final BacklogItemRepository backlogItemRepository;
    private final GitHubCommitLinkRepository commitLinkRepository;
    private final SprintRepository sprintRepository;
    private final TeamAccessGuard teamAccessGuard;

    public CalendarService(CalendarEventRepository calendarEventRepository,
                           CalendarRecurrenceExpander recurrenceExpander,
                           BacklogItemRepository backlogItemRepository,
                           GitHubCommitLinkRepository commitLinkRepository,
                           SprintRepository sprintRepository,
                           TeamAccessGuard teamAccessGuard) {
        this.calendarEventRepository = calendarEventRepository;
        this.recurrenceExpander = recurrenceExpander;
        this.backlogItemRepository = backlogItemRepository;
        this.commitLinkRepository = commitLinkRepository;
        this.sprintRepository = sprintRepository;
        this.teamAccessGuard = teamAccessGuard;
    }

    @Transactional(readOnly = true)
    public CalendarResponse getProjectCalendar(UUID projectId, UUID userId, Instant from, Instant to) {
        teamAccessGuard.requireProjectMembership(projectId, userId);
        if (from == null || to == null || to.isBefore(from)) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    "El rango de fechas es inválido (to debe ser igual o posterior a from).",
                    "Envía parámetros ISO-8601 UTC válidos en 'from' y 'to'."
            );
        }

        List<CalendarEntryResponse> entries = new ArrayList<>();

        // 1. Expand calendar_events
        List<CalendarEvent> events = calendarEventRepository.findByProjectIdOrderByStartAtAsc(projectId);
        for (CalendarEvent event : events) {
            for (CalendarRecurrenceExpander.Occurrence occ : recurrenceExpander.expand(event, from, to)) {
                entries.add(new CalendarEntryResponse(
                        "EVENT",
                        event.getId(),
                        projectId,
                        event.getSprint() != null ? event.getSprint().getId() : null,
                        event.getTitle(),
                        null,
                        event.getType(),
                        null,
                        null,
                        null,
                        false,
                        null,
                        false,
                        occ.startAt(),
                        occ.endAt(),
                        event.getRecurrenceRule(),
                        event.getRecurrenceUntil(),
                        event.getColor(),
                        null,
                        false
                ));
            }
        }

        // 2. Project visible backlog_items
        Optional<Sprint> activeSprintOpt = sprintRepository.findByProjectIdAndStatus(projectId, SprintStatus.ACTIVE);
        List<BacklogItem> items = backlogItemRepository.findByProjectIdAndDeletedAtIsNullOrderByPositionAscCreatedAtAsc(projectId);

        Map<UUID, List<GitHubCommitLink>> linksByItem = new HashMap<>();
        if (!items.isEmpty()) {
            List<UUID> itemIds = items.stream().map(BacklogItem::getId).toList();
            for (GitHubCommitLink link : commitLinkRepository.findByItemIdInOrderByCreatedAtDesc(itemIds)) {
                linksByItem.computeIfAbsent(link.getItem().getId(), ignored -> new ArrayList<>()).add(link);
            }
        }

        for (BacklogItem item : items) {
            Instant itemStart;
            Instant itemEnd;
            boolean allDay;

            if (item.getScheduledStart() != null || item.getScheduledEnd() != null) {
                itemStart = item.getScheduledStart() != null ? item.getScheduledStart() : item.getScheduledEnd();
                itemEnd = item.getScheduledEnd() != null ? item.getScheduledEnd() : item.getScheduledStart();
                allDay = false;
            } else if (activeSprintOpt.isPresent()
                    && Objects.equals(item.getSprintId(), activeSprintOpt.get().getId())) {
                Sprint active = activeSprintOpt.get();
                itemStart = active.getStartDate().atStartOfDay(ZoneOffset.UTC).toInstant();
                itemEnd = active.getEndDate().plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();
                allDay = true;
            } else {
                continue;
            }

            if (CalendarRecurrenceExpander.overlaps(itemStart, itemEnd, from, to)) {
                List<GitHubCommitLink> links = linksByItem.getOrDefault(item.getId(), List.of());
                String latestCommitUrl = links.stream()
                        .filter(l -> l.getStatus() == CommitLinkStatus.LINKED)
                        .map(GitHubCommitLink::getEffectiveUrl)
                        .filter(u -> u != null && !u.isBlank())
                        .findFirst()
                        .orElse(null);
                boolean hasSuggested = links.stream()
                        .anyMatch(l -> l.getStatus() == CommitLinkStatus.SUGGESTED);
                entries.add(new CalendarEntryResponse(
                        "TASK",
                        item.getId(),
                        projectId,
                        item.getSprintId(),
                        item.getTitle(),
                        item.getItemKey(),
                        null,
                        item.getType(),
                        item.getStatus(),
                        item.getAssignee() != null ? item.getAssignee().getId() : null,
                        Boolean.TRUE.equals(item.getIsBlocked()),
                        item.getBlockReason(),
                        allDay,
                        itemStart,
                        itemEnd,
                        RecurrenceRule.NONE,
                        null,
                        resolveTaskColor(item),
                        latestCommitUrl,
                        hasSuggested
                ));
            }
        }

        entries.sort(Comparator.comparing(CalendarEntryResponse::startAt)
                .thenComparing(CalendarEntryResponse::title, String.CASE_INSENSITIVE_ORDER));

        return new CalendarResponse(from, to, entries);
    }

    @Transactional
    public CalendarEventResponse createEvent(UUID projectId, UUID userId, CreateCalendarEventRequest request) {
        TeamAccessGuard.ProjectContext ctx = teamAccessGuard.requireProjectMembership(projectId, userId);
        validateTimeRange(request.startAt(), request.endAt());
        RecurrenceRule rule = request.recurrenceRule() != null ? request.recurrenceRule() : RecurrenceRule.NONE;
        validateRecurrence(rule, request.startAt(), request.recurrenceUntil());

        CalendarEvent event = new CalendarEvent();
        event.setProject(ctx.project());
        if (request.sprintId() != null) {
            Sprint sprint = sprintRepository.findById(request.sprintId())
                    .filter(s -> s.getProject().getId().equals(projectId))
                    .orElseThrow(() -> new BusinessException(
                            HttpStatus.NOT_FOUND,
                            "RESOURCE_NOT_FOUND",
                            "Sprint no encontrado en este proyecto.",
                            "Verifica el identificador del sprint."
                    ));
            if (sprint.getStatus() == SprintStatus.CLOSED) {
                throw new BusinessException(
                        HttpStatus.CONFLICT,
                        "SPRINT_CLOSED_IMMUTABLE",
                        "No se pueden añadir eventos a un sprint cerrado.",
                        "Crea el evento en el sprint activo o sin asociar a un sprint."
                );
            }
            event.setSprint(sprint);
        }
        event.setTitle(request.title().trim());
        event.setType(request.type());
        event.setStartAt(request.startAt());
        event.setEndAt(request.endAt());
        event.setRecurrenceRule(rule);
        event.setRecurrenceUntil(request.recurrenceUntil());
        event.setColor(request.color() != null && !request.color().isBlank() ? request.color().trim() : EVENT_COLOR);
        event.setCreatedBy(ctx.membership().getUser());

        return CalendarEventResponse.from(calendarEventRepository.save(event));
    }

    @Transactional
    public CalendarEventResponse updateEvent(UUID eventId, UUID userId, UpdateCalendarEventRequest request) {
        CalendarEvent event = findEventOrThrow(eventId);
        TeamAccessGuard.ProjectContext ctx = teamAccessGuard.requireProjectMembership(event.getProject().getId(), userId);
        requireEventModifyPermission(event, ctx.membership().getRole(), userId);

        if (request.title() != null) {
            String trimmed = request.title().trim();
            if (trimmed.isEmpty()) {
                throw new BusinessException(
                        HttpStatus.BAD_REQUEST,
                        "VALIDATION_ERROR",
                        "El título del evento no puede estar vacío.",
                        "Introduce un título válido."
                );
            }
            event.setTitle(trimmed);
        }
        if (request.type() != null) {
            if (request.type() != CalendarEventType.CUSTOM
                    && ctx.membership().getRole() == com.agileorganizer.team.TeamRole.DEV) {
                throw new BusinessException(
                        HttpStatus.FORBIDDEN,
                        "FORBIDDEN_ROLE",
                        "Un DEV no puede convertir un evento personalizado en una ceremonia de sprint.",
                        "Usa el tipo Reunión personalizada."
                );
            }
            event.setType(request.type());
        }
        Instant newStart = request.startAt() != null ? request.startAt() : event.getStartAt();
        Instant newEnd = request.endAt() != null ? request.endAt() : event.getEndAt();
        validateTimeRange(newStart, newEnd);
        RecurrenceRule nextRule = request.recurrenceRule() != null ? request.recurrenceRule() : event.getRecurrenceRule();
        LocalDate nextUntil = nextRule == RecurrenceRule.NONE
                ? null
                : (request.recurrenceUntil() != null ? request.recurrenceUntil() : event.getRecurrenceUntil());
        validateRecurrence(nextRule, newStart, nextUntil);
        event.setStartAt(newStart);
        event.setEndAt(newEnd);
        event.setRecurrenceRule(nextRule);
        event.setRecurrenceUntil(nextUntil);
        if (request.color() != null && !request.color().isBlank()) {
            event.setColor(request.color().trim());
        }

        return CalendarEventResponse.from(calendarEventRepository.save(event));
    }

    @Transactional
    public void deleteEvent(UUID eventId, UUID userId) {
        CalendarEvent event = findEventOrThrow(eventId);
        TeamAccessGuard.ProjectContext ctx = teamAccessGuard.requireProjectMembership(event.getProject().getId(), userId);
        requireEventModifyPermission(event, ctx.membership().getRole(), userId);
        calendarEventRepository.delete(event);
    }

    private void requireEventModifyPermission(CalendarEvent event, com.agileorganizer.team.TeamRole role, UUID userId) {
        if (role == com.agileorganizer.team.TeamRole.OWNER
                || role == com.agileorganizer.team.TeamRole.PO
                || role == com.agileorganizer.team.TeamRole.SM) {
            return;
        }
        boolean isOwnCustomEvent = event.getSprint() == null
                && event.getType() == CalendarEventType.CUSTOM
                && event.getCreatedBy() != null
                && userId.equals(event.getCreatedBy().getId());
        if (!isOwnCustomEvent) {
            throw new BusinessException(
                    HttpStatus.FORBIDDEN,
                    "FORBIDDEN_ROLE",
                    "Solo OWNER, PO o SM pueden modificar o eliminar ceremonias o eventos de otros miembros.",
                    "Puedes editar o eliminar únicamente tus propios eventos personalizados."
            );
        }
    }

    private void validateRecurrence(RecurrenceRule rule, Instant startAt, LocalDate recurrenceUntil) {
        if (rule != null && rule != RecurrenceRule.NONE && recurrenceUntil != null && startAt != null) {
            LocalDate startDate = startAt.atOffset(ZoneOffset.UTC).toLocalDate();
            if (recurrenceUntil.isBefore(startDate)) {
                throw new BusinessException(
                        HttpStatus.BAD_REQUEST,
                        "VALIDATION_ERROR",
                        "La fecha límite de repetición no puede ser anterior a la fecha de inicio del evento.",
                        "Elige una fecha igual o posterior al inicio del evento."
                );
            }
        }
    }

    @Transactional
    public void createSprintCeremonies(Project project, Sprint sprint, User actor) {
        LocalDate start = sprint.getStartDate();
        LocalDate end = sprint.getEndDate();

        CalendarEvent planning = buildEvent(
                project, sprint,
                "Sprint Planning - " + sprint.getName(),
                CalendarEventType.PLANNING,
                start.atTime(LocalTime.of(9, 0)).toInstant(ZoneOffset.UTC),
                start.atTime(LocalTime.of(10, 0)).toInstant(ZoneOffset.UTC),
                RecurrenceRule.NONE,
                null,
                EVENT_COLOR,
                actor
        );
        CalendarEvent daily = buildEvent(
                project, sprint,
                "Daily Scrum - " + sprint.getName(),
                CalendarEventType.DAILY,
                start.atTime(LocalTime.of(10, 0)).toInstant(ZoneOffset.UTC),
                start.atTime(LocalTime.of(10, 15)).toInstant(ZoneOffset.UTC),
                RecurrenceRule.WEEKDAYS,
                end,
                EVENT_COLOR,
                actor
        );
        CalendarEvent review = buildEvent(
                project, sprint,
                "Sprint Review - " + sprint.getName(),
                CalendarEventType.REVIEW,
                end.atTime(LocalTime.of(15, 0)).toInstant(ZoneOffset.UTC),
                end.atTime(LocalTime.of(16, 0)).toInstant(ZoneOffset.UTC),
                RecurrenceRule.NONE,
                null,
                EVENT_COLOR,
                actor
        );
        CalendarEvent retro = buildEvent(
                project, sprint,
                "Sprint Retro - " + sprint.getName(),
                CalendarEventType.RETRO,
                end.atTime(LocalTime.of(16, 0)).toInstant(ZoneOffset.UTC),
                end.atTime(LocalTime.of(17, 0)).toInstant(ZoneOffset.UTC),
                RecurrenceRule.NONE,
                null,
                EVENT_COLOR,
                actor
        );
        calendarEventRepository.saveAll(List.of(planning, daily, review, retro));
    }

    @Transactional
    public CalendarEvent createDefaultDailyEvent(Project project, Sprint sprint, User actor) {
        LocalDate start = sprint.getStartDate();
        CalendarEvent daily = buildEvent(
                project, sprint,
                "Daily Scrum",
                CalendarEventType.DAILY,
                start.atTime(LocalTime.of(10, 0)).toInstant(ZoneOffset.UTC),
                start.atTime(LocalTime.of(10, 15)).toInstant(ZoneOffset.UTC),
                RecurrenceRule.WEEKDAYS,
                sprint.getEndDate(),
                EVENT_COLOR,
                actor
        );
        return calendarEventRepository.save(daily);
    }

    private CalendarEvent buildEvent(Project project, Sprint sprint, String title, CalendarEventType type,
                                     Instant startAt, Instant endAt, RecurrenceRule rule,
                                     LocalDate recurrenceUntil, String color, User actor) {
        CalendarEvent e = new CalendarEvent();
        e.setProject(project);
        e.setSprint(sprint);
        e.setTitle(title);
        e.setType(type);
        e.setStartAt(startAt);
        e.setEndAt(endAt);
        e.setRecurrenceRule(rule);
        e.setRecurrenceUntil(recurrenceUntil);
        e.setColor(color);
        e.setCreatedBy(actor);
        return e;
    }

    private String resolveTaskColor(BacklogItem item) {
        if (Boolean.TRUE.equals(item.getIsBlocked())) {
            return COLOR_BLOCKED;
        }
        if (item.getType() == ItemType.STORY) {
            return COLOR_STORY;
        }
        if (item.getType() == ItemType.BUG) {
            return COLOR_BUG;
        }
        return COLOR_TASK;
    }

    private void validateTimeRange(Instant startAt, Instant endAt) {
        if (startAt == null || endAt == null || !endAt.isAfter(startAt)) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    "La fecha de fin debe ser posterior a la fecha de inicio.",
                    "Ajusta el horario del evento para que la fecha de fin sea posterior a la de inicio."
            );
        }
    }

    private CalendarEvent findEventOrThrow(UUID eventId) {
        return calendarEventRepository.findById(eventId)
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "Evento de calendario no encontrado.",
                        "Recarga el calendario e inténtalo de nuevo."
                ));
    }
}
