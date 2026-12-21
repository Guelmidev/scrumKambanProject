package com.agileorganizer.demo;

import com.agileorganizer.audit.AuditLog;
import com.agileorganizer.audit.AuditLogRepository;
import com.agileorganizer.calendar.CalendarEvent;
import com.agileorganizer.calendar.CalendarEventRepository;
import com.agileorganizer.calendar.CalendarEventType;
import com.agileorganizer.calendar.CalendarService;
import com.agileorganizer.calendar.RecurrenceRule;
import com.agileorganizer.github.CommitLinkStatus;
import com.agileorganizer.github.GitHubCommitLink;
import com.agileorganizer.github.GitHubCommitLinkRepository;
import com.agileorganizer.item.*;
import com.agileorganizer.notification.NotificationService;
import com.agileorganizer.notification.NotificationType;
import com.agileorganizer.project.Methodology;
import com.agileorganizer.project.Project;
import com.agileorganizer.project.ProjectRepository;
import com.agileorganizer.sprint.*;
import com.agileorganizer.team.*;
import com.agileorganizer.user.AuthProvider;
import com.agileorganizer.user.ThemePreference;
import com.agileorganizer.user.User;
import com.agileorganizer.user.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

@Component
@Profile({"dev", "demo"})
public class DemoDataSeeder implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoDataSeeder.class);
    public static final String DEMO_TEAM_SLUG = "equipo-demo";

    private final UserRepository userRepository;
    private final TeamRepository teamRepository;
    private final TeamMemberRepository teamMemberRepository;
    private final TeamInvitationRepository teamInvitationRepository;
    private final ProjectRepository projectRepository;
    private final SprintRepository sprintRepository;
    private final BacklogItemRepository backlogItemRepository;
    private final ChecklistItemRepository checklistItemRepository;
    private final TaskCommentRepository taskCommentRepository;
    private final AuditLogRepository auditLogRepository;
    private final CalendarEventRepository calendarEventRepository;
    private final RetrospectiveNoteRepository retrospectiveNoteRepository;
    private final GitHubCommitLinkRepository gitHubCommitLinkRepository;
    private final NotificationService notificationService;
    private final PasswordEncoder passwordEncoder;

    public DemoDataSeeder(UserRepository userRepository,
                          TeamRepository teamRepository,
                          TeamMemberRepository teamMemberRepository,
                          TeamInvitationRepository teamInvitationRepository,
                          ProjectRepository projectRepository,
                          SprintRepository sprintRepository,
                          BacklogItemRepository backlogItemRepository,
                          ChecklistItemRepository checklistItemRepository,
                          TaskCommentRepository taskCommentRepository,
                          AuditLogRepository auditLogRepository,
                          CalendarEventRepository calendarEventRepository,
                          RetrospectiveNoteRepository retrospectiveNoteRepository,
                          GitHubCommitLinkRepository gitHubCommitLinkRepository,
                          NotificationService notificationService,
                          PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.teamRepository = teamRepository;
        this.teamMemberRepository = teamMemberRepository;
        this.teamInvitationRepository = teamInvitationRepository;
        this.projectRepository = projectRepository;
        this.sprintRepository = sprintRepository;
        this.backlogItemRepository = backlogItemRepository;
        this.checklistItemRepository = checklistItemRepository;
        this.taskCommentRepository = taskCommentRepository;
        this.auditLogRepository = auditLogRepository;
        this.calendarEventRepository = calendarEventRepository;
        this.retrospectiveNoteRepository = retrospectiveNoteRepository;
        this.gitHubCommitLinkRepository = gitHubCommitLinkRepository;
        this.notificationService = notificationService;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    @Transactional
    public void run(String... args) {
        if (teamRepository.existsBySlug(DEMO_TEAM_SLUG)) {
            log.info("Demo seed already present (team slug '{}'), skipping.", DEMO_TEAM_SLUG);
            return;
        }

        log.info("Seeding Agile Organizer demo dataset...");
        String demoPasswordHash = passwordEncoder.encode("demo1234");
        LocalDate today = LocalDate.now(ZoneOffset.UTC);

        // 1. Users
        User owner = ensureUser("Carlos Ruiz (PO)", "owner@demo.local", demoPasswordHash, null);
        User sm = ensureUser("Marta Vega (SM)", "sm@demo.local", demoPasswordHash, null);
        User dev = ensureUser("Lucía Gómez (DEV)", "dev@demo.local", demoPasswordHash, "lucia-dev");

        // 2. Team & memberships
        Team team = new Team();
        team.setName("Equipo Demo");
        team.setSlug(DEMO_TEAM_SLUG);
        team.setCreatedAt(today.minusDays(25).atStartOfDay(ZoneOffset.UTC).toInstant());
        team = teamRepository.save(team);

        addMember(team, owner, TeamRole.OWNER);
        addMember(team, sm, TeamRole.SM);
        addMember(team, dev, TeamRole.DEV);

        TeamInvitation invitation = new TeamInvitation();
        invitation.setTeam(team);
        invitation.setType(InvitationType.CODE);
        invitation.setCode("DEMO-2026");
        invitation.setRole(TeamRole.DEV);
        invitation.setUsedCount(0);
        invitation.setStatus(InvitationStatus.ACTIVE);
        invitation.setCreatedBy(owner);
        teamInvitationRepository.save(invitation);

        // 3. SCRUM project
        Project project = new Project();
        project.setTeam(team);
        project.setName("Plataforma Agile Demo");
        project.setProjectKey("DEMO");
        project.setMethodology(Methodology.SCRUM);
        project.setWipInProgressLimit(3);
        project.setWipReviewLimit(3);
        project.setGithubRepoUrl("https://github.com/agile-demo/plataforma-agile");
        project.setGithubWebhookSecret("demo-webhook-secret");
        project.setItemSequence(9);
        project.setCreatedAt(today.minusDays(25).atStartOfDay(ZoneOffset.UTC).toInstant());
        project = projectRepository.save(project);

        // 4. Sprint 1 (CLOSED)
        Sprint sprint1 = new Sprint();
        sprint1.setProject(project);
        sprint1.setName("Sprint 1 — Base de plataforma");
        sprint1.setGoal("Configurar autenticación, equipos y tablero inicial.");
        sprint1.setStartDate(today.minusDays(21));
        sprint1.setEndDate(today.minusDays(8));
        sprint1.setStatus(SprintStatus.CLOSED);
        sprint1.setInitialCommittedPoints(13);
        sprint1.setStartedAt(today.minusDays(21).atTime(9, 0).toInstant(ZoneOffset.UTC));
        sprint1.setClosedAt(today.minusDays(8).atTime(17, 0).toInstant(ZoneOffset.UTC));
        sprint1 = sprintRepository.save(sprint1);

        BacklogItem s1Item1 = createItem(project, sprint1.getId(), "DEMO-1", "Autenticación JWT con cookies HttpOnly",
                ItemType.STORY, ItemStatus.DONE, 5, Priority.HIGH, dev, List.of("auth", "jwt", "cookie"), 0, false, null,
                today.minusDays(22).atTime(10, 0).toInstant(ZoneOffset.UTC),
                today.minusDays(20).atTime(9, 0).toInstant(ZoneOffset.UTC),
                today.minusDays(16).atTime(16, 0).toInstant(ZoneOffset.UTC), null, null);

        BacklogItem s1Item2 = createItem(project, sprint1.getId(), "DEMO-2", "CRUD de equipos e invitaciones",
                ItemType.STORY, ItemStatus.DONE, 8, Priority.HIGH, sm, List.of("equipos", "invitaciones"), 1, false, null,
                today.minusDays(22).atTime(11, 0).toInstant(ZoneOffset.UTC),
                today.minusDays(18).atTime(9, 0).toInstant(ZoneOffset.UTC),
                today.minusDays(10).atTime(15, 0).toInstant(ZoneOffset.UTC), null, null);

        saveAudit(project, s1Item1, sprint1.getId(), owner, "sprintId", null, sprint1.getId().toString(),
                today.minusDays(21).atTime(9, 0).toInstant(ZoneOffset.UTC));
        saveAudit(project, s1Item1, sprint1.getId(), dev, "status", "IN_REVIEW", "DONE",
                today.minusDays(16).atTime(16, 0).toInstant(ZoneOffset.UTC));
        saveAudit(project, s1Item2, sprint1.getId(), owner, "sprintId", null, sprint1.getId().toString(),
                today.minusDays(21).atTime(9, 0).toInstant(ZoneOffset.UTC));
        saveAudit(project, s1Item2, sprint1.getId(), sm, "status", "IN_REVIEW", "DONE",
                today.minusDays(10).atTime(15, 0).toInstant(ZoneOffset.UTC));

        RetrospectiveNote retro1 = new RetrospectiveNote();
        retro1.setSprint(sprint1);
        retro1.setCategory(RetroCategory.WENT_WELL);
        retro1.setContent("Buena cadencia en las Dailies y entregas tempranas.");
        retro1.setOwner(sm);
        retro1.setCreatedAt(today.minusDays(8).atTime(16, 30).toInstant(ZoneOffset.UTC));
        retrospectiveNoteRepository.save(retro1);

        // 5. Sprint 2 (ACTIVE — mid-way)
        LocalDate s2Start = today.minusDays(6);
        LocalDate s2End = today.plusDays(7);
        Sprint sprint2 = new Sprint();
        sprint2.setProject(project);
        sprint2.setName("Sprint 2 — Sprints, Calendario y Métricas");
        sprint2.setGoal("Entregar ciclo de sprints, calendario automático UTC y burndown.");
        sprint2.setStartDate(s2Start);
        sprint2.setEndDate(s2End);
        sprint2.setStatus(SprintStatus.ACTIVE);
        sprint2.setInitialCommittedPoints(24);
        sprint2.setStartedAt(s2Start.atTime(9, 0).toInstant(ZoneOffset.UTC));
        sprint2 = sprintRepository.save(sprint2);

        // Tasks across all columns
        createItem(project, null, "DEMO-3", "Exportación avanzada a PDF",
                ItemType.STORY, ItemStatus.BACKLOG, 5, Priority.LOW, null, List.of("export", "pdf"), 0, false, null,
                today.minusDays(10).atTime(10, 0).toInstant(ZoneOffset.UTC), null, null, null, null);

        BacklogItem todoItem = createItem(project, sprint2.getId(), "DEMO-4", "Diseñar vista de métricas Burndown",
                ItemType.STORY, ItemStatus.TODO, 5, Priority.MEDIUM, dev, List.of("metricas", "burndown"), 0, false, null,
                s2Start.minusDays(1).atTime(10, 0).toInstant(ZoneOffset.UTC), null, null,
                today.plusDays(2).atTime(9, 0).toInstant(ZoneOffset.UTC),
                today.plusDays(3).atTime(17, 0).toInstant(ZoneOffset.UTC));

        BacklogItem blockedItem = createItem(project, sprint2.getId(), "DEMO-5", "Corregir zona horaria en filtro semanal",
                ItemType.BUG, ItemStatus.IN_PROGRESS, 3, Priority.CRITICAL, dev, List.of("utc", "calendario", "bug"), 0,
                true, "Esperando confirmación de formato ISO-8601 con producto",
                s2Start.minusDays(1).atTime(12, 0).toInstant(ZoneOffset.UTC),
                s2Start.plusDays(2).atTime(9, 0).toInstant(ZoneOffset.UTC), null, null, null);

        BacklogItem inReviewItem = createItem(project, sprint2.getId(), "DEMO-6", "Implementar login con Google OAuth2",
                ItemType.STORY, ItemStatus.IN_REVIEW, 8, Priority.HIGH, dev, List.of("login", "google", "oauth"), 0,
                false, null,
                s2Start.minusDays(1).atTime(14, 0).toInstant(ZoneOffset.UTC),
                s2Start.plusDays(1).atTime(9, 0).toInstant(ZoneOffset.UTC), null,
                today.atTime(9, 0).toInstant(ZoneOffset.UTC),
                today.atTime(17, 0).toInstant(ZoneOffset.UTC));

        BacklogItem doneItem1 = createItem(project, sprint2.getId(), "DEMO-7", "Migración Flyway V2 con índice parcial",
                ItemType.TASK, ItemStatus.DONE, 3, Priority.HIGH, sm, List.of("flyway", "sql", "sprint"), 0,
                false, null,
                s2Start.minusDays(1).atTime(15, 0).toInstant(ZoneOffset.UTC),
                s2Start.atTime(10, 0).toInstant(ZoneOffset.UTC),
                s2Start.plusDays(1).atTime(16, 0).toInstant(ZoneOffset.UTC), null, null);

        BacklogItem doneItem2 = createItem(project, sprint2.getId(), "DEMO-8", "Endpoint de retrospectiva por sprint",
                ItemType.TASK, ItemStatus.DONE, 5, Priority.MEDIUM, dev, List.of("retro", "sprint"), 1,
                false, null,
                s2Start.minusDays(1).atTime(16, 0).toInstant(ZoneOffset.UTC),
                s2Start.plusDays(1).atTime(9, 0).toInstant(ZoneOffset.UTC),
                s2Start.plusDays(4).atTime(15, 0).toInstant(ZoneOffset.UTC), null, null);

        // Checklist half completed on blockedItem
        ChecklistItem c1 = new ChecklistItem();
        c1.setItem(blockedItem);
        c1.setText("Reproducir fallo con fecha UTC límite");
        c1.setIsCompleted(true);
        c1.setPosition(0);

        ChecklistItem c2 = new ChecklistItem();
        c2.setItem(blockedItem);
        c2.setText("Confirmar criterio con PO");
        c2.setIsCompleted(false);
        c2.setPosition(1);

        ChecklistItem c3 = new ChecklistItem();
        c3.setItem(blockedItem);
        c3.setText("Añadir test de regresión");
        c3.setIsCompleted(false);
        c3.setPosition(2);
        checklistItemRepository.saveAll(List.of(c1, c2, c3));

        // Sample comment
        TaskComment comment = new TaskComment();
        comment.setItem(inReviewItem);
        comment.setAuthor(dev);
        comment.setContent("Flujo OAuth listo para revisión del equipo.");
        comment.setCreatedAt(today.minusDays(1).atTime(14, 0).toInstant(ZoneOffset.UTC));
        taskCommentRepository.save(comment);

        // Historical daily audit_logs for Sprint 2 Burndown
        Instant s2StartInstant = s2Start.atTime(9, 0).toInstant(ZoneOffset.UTC);
        for (BacklogItem it : List.of(todoItem, blockedItem, inReviewItem, doneItem1, doneItem2)) {
            saveAudit(project, it, sprint2.getId(), sm, "sprintId", null, sprint2.getId().toString(), s2StartInstant);
            saveAudit(project, it, sprint2.getId(), sm, "storyPoints", null, it.getStoryPoints().toString(), s2StartInstant);
            saveAudit(project, it, sprint2.getId(), sm, "status", null, "TODO", s2StartInstant);
        }
        saveAudit(project, doneItem1, sprint2.getId(), sm, "status", "TODO", "IN_PROGRESS",
                s2Start.atTime(10, 0).toInstant(ZoneOffset.UTC));
        saveAudit(project, doneItem1, sprint2.getId(), sm, "status", "IN_PROGRESS", "IN_REVIEW",
                s2Start.plusDays(1).atTime(11, 0).toInstant(ZoneOffset.UTC));
        saveAudit(project, doneItem1, sprint2.getId(), owner, "status", "IN_REVIEW", "DONE",
                s2Start.plusDays(1).atTime(16, 0).toInstant(ZoneOffset.UTC));

        saveAudit(project, blockedItem, sprint2.getId(), dev, "status", "TODO", "IN_PROGRESS",
                s2Start.plusDays(2).atTime(9, 0).toInstant(ZoneOffset.UTC));

        saveAudit(project, inReviewItem, sprint2.getId(), dev, "status", "TODO", "IN_PROGRESS",
                s2Start.plusDays(2).atTime(10, 0).toInstant(ZoneOffset.UTC));
        saveAudit(project, inReviewItem, sprint2.getId(), dev, "status", "IN_PROGRESS", "IN_REVIEW",
                s2Start.plusDays(3).atTime(15, 0).toInstant(ZoneOffset.UTC));

        saveAudit(project, doneItem2, sprint2.getId(), dev, "status", "TODO", "IN_PROGRESS",
                s2Start.plusDays(2).atTime(14, 0).toInstant(ZoneOffset.UTC));
        saveAudit(project, doneItem2, sprint2.getId(), dev, "status", "IN_PROGRESS", "IN_REVIEW",
                s2Start.plusDays(3).atTime(16, 0).toInstant(ZoneOffset.UTC));
        saveAudit(project, doneItem2, sprint2.getId(), owner, "status", "IN_REVIEW", "DONE",
                s2Start.plusDays(4).atTime(15, 0).toInstant(ZoneOffset.UTC));

        // 6. Calendar ceremonies including recurring Daily WEEKDAYS 10:00 UTC
        saveEvent(project, sprint2, "Sprint Planning - Sprint 2", CalendarEventType.PLANNING,
                s2Start.atTime(9, 0).toInstant(ZoneOffset.UTC),
                s2Start.atTime(10, 0).toInstant(ZoneOffset.UTC),
                RecurrenceRule.NONE, null, CalendarService.EVENT_COLOR, sm);
        saveEvent(project, sprint2, "Daily Scrum", CalendarEventType.DAILY,
                s2Start.atTime(10, 0).toInstant(ZoneOffset.UTC),
                s2Start.atTime(10, 15).toInstant(ZoneOffset.UTC),
                RecurrenceRule.WEEKDAYS, s2End, CalendarService.EVENT_COLOR, sm);
        saveEvent(project, sprint2, "Sprint Review - Sprint 2", CalendarEventType.REVIEW,
                s2End.atTime(15, 0).toInstant(ZoneOffset.UTC),
                s2End.atTime(16, 0).toInstant(ZoneOffset.UTC),
                RecurrenceRule.NONE, null, CalendarService.EVENT_COLOR, sm);
        saveEvent(project, sprint2, "Sprint Retro - Sprint 2", CalendarEventType.RETRO,
                s2End.atTime(16, 0).toInstant(ZoneOffset.UTC),
                s2End.atTime(17, 0).toInstant(ZoneOffset.UTC),
                RecurrenceRule.NONE, null, CalendarService.EVENT_COLOR, sm);

        // 7. Demo GitHub commit links (1 LINKED + 1 SUGGESTED)
        GitHubCommitLink linkedCommit = new GitHubCommitLink();
        linkedCommit.setItem(inReviewItem);
        linkedCommit.setDeliveryId("demo-delivery-linked-001");
        linkedCommit.setCommitSha("a1b2c3d4e5f678901234567890abcdef12345678");
        linkedCommit.setCommitMessage("feat(auth): implementar login con Google OAuth2 y cookie HttpOnly");
        linkedCommit.setBranch("feat/google-oauth");
        linkedCommit.setAuthorUsername(dev.getGithubUsername());
        linkedCommit.setAuthorEmail(dev.getEmail());
        linkedCommit.setCommitUrl("https://github.com/agile-demo/plataforma-agile/commit/a1b2c3d4e5f678901234567890abcdef12345678");
        linkedCommit.setCompareUrl("https://github.com/agile-demo/plataforma-agile/compare/99887766...a1b2c3d4");
        linkedCommit.setMatchScore(new BigDecimal("0.857"));
        linkedCommit.setStatus(CommitLinkStatus.LINKED);
        linkedCommit.setCreatedAt(s2Start.plusDays(3).atTime(14, 55).toInstant(ZoneOffset.UTC));

        GitHubCommitLink suggestedCommit = new GitHubCommitLink();
        suggestedCommit.setItem(todoItem);
        suggestedCommit.setDeliveryId("demo-delivery-suggested-002");
        suggestedCommit.setCommitSha("f9e8d7c6b5a432109876543210fedcba87654321");
        suggestedCommit.setCommitMessage("chore: preparar estructura inicial para graficas de metricas");
        suggestedCommit.setBranch("feat/burndown-ui");
        suggestedCommit.setAuthorUsername(dev.getGithubUsername());
        suggestedCommit.setAuthorEmail(dev.getEmail());
        suggestedCommit.setCommitUrl("https://github.com/agile-demo/plataforma-agile/commit/f9e8d7c6b5a432109876543210fedcba87654321");
        suggestedCommit.setCompareUrl(null);
        suggestedCommit.setMatchScore(new BigDecimal("0.333"));
        suggestedCommit.setStatus(CommitLinkStatus.SUGGESTED);
        suggestedCommit.setCreatedAt(today.atTime(9, 30).toInstant(ZoneOffset.UTC));
        gitHubCommitLinkRepository.saveAll(List.of(linkedCommit, suggestedCommit));

        // 8. Sample notification
        notificationService.notify(
                owner,
                project,
                NotificationType.REVIEW_REQUESTED,
                "La tarea DEMO-6 está lista para revisión: Implementar login con Google OAuth2",
                "/projects/" + project.getId() + "/board?item=" + inReviewItem.getId()
        );

        log.info("Demo seed completed: team='{}', project='DEMO', invitationCode='DEMO-2026'.", DEMO_TEAM_SLUG);
    }

    private User ensureUser(String name, String email, String passwordHash, String githubUsername) {
        return userRepository.findByEmailIgnoreCase(email).orElseGet(() -> {
            User u = new User();
            u.setName(name);
            u.setEmail(email);
            u.setPasswordHash(passwordHash);
            u.setAuthProvider(AuthProvider.LOCAL);
            u.setGithubUsername(githubUsername);
            u.setThemePreference(ThemePreference.SYSTEM);
            u.setCreatedAt(Instant.now().minus(30, ChronoUnit.DAYS));
            return userRepository.save(u);
        });
    }

    private void addMember(Team team, User user, TeamRole role) {
        TeamMember m = new TeamMember();
        m.setTeam(team);
        m.setUser(user);
        m.setRole(role);
        m.setJoinedAt(Instant.now().minus(25, ChronoUnit.DAYS));
        teamMemberRepository.save(m);
    }

    private BacklogItem createItem(Project project, UUID sprintId, String key, String title,
                                   ItemType type, ItemStatus status, Integer points, Priority priority,
                                   User assignee, List<String> keywords, int position,
                                   boolean blocked, String blockReason,
                                   Instant createdAt, Instant startedAt, Instant completedAt,
                                   Instant scheduledStart, Instant scheduledEnd) {
        BacklogItem item = new BacklogItem();
        item.setProject(project);
        item.setSprintId(sprintId);
        item.setItemKey(key);
        item.setTitle(title);
        item.setType(type);
        item.setStatus(status);
        item.setStoryPoints(points);
        item.setPriority(priority);
        item.setAssignee(assignee);
        item.setKeywords(keywords);
        item.setPosition(position);
        item.setIsBlocked(blocked);
        item.setBlockReason(blockReason);
        item.setCreatedAt(createdAt);
        item.setStartedAt(startedAt);
        item.setCompletedAt(completedAt);
        item.setScheduledStart(scheduledStart);
        item.setScheduledEnd(scheduledEnd);
        return backlogItemRepository.save(item);
    }

    private void saveAudit(Project project, BacklogItem item, UUID sprintId, User actor,
                           String field, String oldValue, String newValue, Instant createdAt) {
        AuditLog entry = new AuditLog();
        entry.setProject(project);
        entry.setItem(item);
        entry.setSprintId(sprintId);
        entry.setActor(actor);
        entry.setField(field);
        entry.setOldValue(oldValue);
        entry.setNewValue(newValue);
        entry.setCreatedAt(createdAt);
        auditLogRepository.save(entry);
    }

    private void saveEvent(Project project, Sprint sprint, String title, CalendarEventType type,
                           Instant startAt, Instant endAt, RecurrenceRule rule,
                           LocalDate recurrenceUntil, String color, User actor) {
        CalendarEvent event = new CalendarEvent();
        event.setProject(project);
        event.setSprint(sprint);
        event.setTitle(title);
        event.setType(type);
        event.setStartAt(startAt);
        event.setEndAt(endAt);
        event.setRecurrenceRule(rule);
        event.setRecurrenceUntil(recurrenceUntil);
        event.setColor(color);
        event.setCreatedBy(actor);
        calendarEventRepository.save(event);
    }
}
