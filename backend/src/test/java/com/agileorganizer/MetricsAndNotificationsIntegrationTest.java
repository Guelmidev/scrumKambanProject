package com.agileorganizer;

import com.agileorganizer.audit.AuditLog;
import com.agileorganizer.audit.AuditLogRepository;
import com.agileorganizer.demo.DemoDataSeeder;
import com.agileorganizer.item.BacklogItem;
import com.agileorganizer.item.BacklogItemRepository;
import com.agileorganizer.item.ItemStatus;
import com.agileorganizer.project.Project;
import com.agileorganizer.project.ProjectRepository;
import com.agileorganizer.sprint.Sprint;
import com.agileorganizer.sprint.SprintRepository;
import com.agileorganizer.sprint.SprintStatus;
import com.agileorganizer.team.TeamRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class MetricsAndNotificationsIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ProjectRepository projectRepository;

    @Autowired
    private SprintRepository sprintRepository;

    @Autowired
    private BacklogItemRepository backlogItemRepository;

    @Autowired
    private AuditLogRepository auditLogRepository;

    @Autowired
    private TeamRepository teamRepository;

    @Autowired
    private com.agileorganizer.user.UserRepository userRepository;

    @Autowired
    private com.agileorganizer.team.TeamMemberRepository teamMemberRepository;

    @Autowired
    private com.agileorganizer.team.TeamInvitationRepository teamInvitationRepository;

    @Autowired
    private com.agileorganizer.item.ChecklistItemRepository checklistItemRepository;

    @Autowired
    private com.agileorganizer.item.TaskCommentRepository taskCommentRepository;

    @Autowired
    private com.agileorganizer.github.GitHubCommitLinkRepository gitHubCommitLinkRepository;

    @Autowired
    private com.agileorganizer.calendar.CalendarEventRepository calendarEventRepository;

    @Autowired
    private com.agileorganizer.sprint.RetrospectiveNoteRepository retrospectiveNoteRepository;

    @Autowired
    private com.agileorganizer.notification.NotificationService notificationService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void sprintMetricsComputesVelocityAverageBurndownAndScopeCreepWithoutZeroDivision() throws Exception {
        UserSession owner = registerUser("Metrics Owner", "metrics-" + UUID.randomUUID() + "@example.com");
        String teamId = createTeam(owner.cookie, "Metrics Team");
        String projectIdStr = createProject(owner.cookie, teamId, "Metrics Proj", "MET", "SCRUM");
        UUID projectId = UUID.fromString(projectIdStr);
        Project project = projectRepository.findById(projectId).orElseThrow();

        // 1. PLANNED sprint with P_0 = 0 -> scopeCreepPercent must be 0.0 (no division by zero)
        Sprint zeroSprint = new Sprint();
        zeroSprint.setProject(project);
        zeroSprint.setName("Zero Sprint");
        zeroSprint.setGoal("Empty");
        zeroSprint.setStartDate(LocalDate.of(2026, 10, 1));
        zeroSprint.setEndDate(LocalDate.of(2026, 10, 5));
        zeroSprint.setStatus(SprintStatus.PLANNED);
        zeroSprint.setInitialCommittedPoints(0);
        zeroSprint = sprintRepository.save(zeroSprint);

        mockMvc.perform(get("/api/sprints/{id}/metrics", zeroSprint.getId()).cookie(owner.cookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.scopeCreepPercent").value(0.0))
                .andExpect(jsonPath("$.velocity").value(0))
                .andExpect(jsonPath("$.averageVelocity").value(0.0));

        // 2. Seed 4 CLOSED sprints to verify averageVelocity uses only last 3 (10, 20, 30 -> avg = 20.0)
        int[] velocities = {100, 10, 20, 30};
        for (int i = 0; i < velocities.length; i++) {
            Sprint closed = new Sprint();
            closed.setProject(project);
            closed.setName("Closed " + i);
            closed.setGoal("Goal " + i);
            closed.setStartDate(LocalDate.of(2026, 8, 1).plusDays(i * 10L));
            closed.setEndDate(LocalDate.of(2026, 8, 5).plusDays(i * 10L));
            closed.setStatus(SprintStatus.CLOSED);
            closed.setInitialCommittedPoints(velocities[i]);
            closed.setStartedAt(closed.getStartDate().atStartOfDay(ZoneOffset.UTC).toInstant());
            closed.setClosedAt(closed.getEndDate().atTime(17, 0).toInstant(ZoneOffset.UTC));
            closed = sprintRepository.save(closed);

            BacklogItem done = new BacklogItem();
            done.setProject(project);
            done.setSprintId(closed.getId());
            done.setItemKey("MET-C" + i);
            done.setTitle("Done " + i);
            done.setStatus(ItemStatus.DONE);
            done.setStoryPoints(velocities[i]);
            done.setCreatedAt(closed.getStartedAt());
            done.setStartedAt(closed.getStartedAt());
            done.setCompletedAt(closed.getClosedAt());
            backlogItemRepository.save(done);
        }

        // 3. Active sprint: 4 days (day 0..4), P_0 = 10 (itemA=5, itemB=5), itemC=2 added after start
        // -> scopeCreepPercent = (2 + 3) / 10 * 100 = 50.0% when itemB re-estimated 5 -> 8
        Sprint active = new Sprint();
        active.setProject(project);
        active.setName("Active Sprint");
        active.setGoal("Burndown test");
        active.setStartDate(LocalDate.of(2026, 12, 1));
        active.setEndDate(LocalDate.of(2026, 12, 5));
        active.setStatus(SprintStatus.ACTIVE);
        active.setInitialCommittedPoints(10);
        active.setStartedAt(Instant.parse("2026-12-01T09:00:00Z"));
        active = sprintRepository.save(active);

        BacklogItem itemA = createSavedItem(project, active.getId(), "MET-A1", "Item A", ItemStatus.DONE, 5, false,
                Instant.parse("2026-11-30T10:00:00Z"), Instant.parse("2026-12-01T10:00:00Z"), Instant.parse("2026-12-03T15:00:00Z"));
        BacklogItem itemB = createSavedItem(project, active.getId(), "MET-B1", "Item B", ItemStatus.IN_PROGRESS, 8, false,
                Instant.parse("2026-11-30T10:00:00Z"), Instant.parse("2026-12-02T10:00:00Z"), null);
        BacklogItem itemC = createSavedItem(project, active.getId(), "MET-C9", "Item C Added", ItemStatus.TODO, 2, true,
                Instant.parse("2026-12-03T11:00:00Z"), null, null);

        saveLog(project, itemA, active.getId(), "sprintId", null, active.getId().toString(), Instant.parse("2026-12-01T09:00:00Z"));
        saveLog(project, itemA, active.getId(), "storyPoints", null, "5", Instant.parse("2026-12-01T09:00:00Z"));
        saveLog(project, itemA, active.getId(), "status", "TODO", "DONE", Instant.parse("2026-12-03T15:00:00Z"));

        saveLog(project, itemB, active.getId(), "sprintId", null, active.getId().toString(), Instant.parse("2026-12-01T09:00:00Z"));
        saveLog(project, itemB, active.getId(), "storyPoints", null, "5", Instant.parse("2026-12-01T09:00:00Z"));
        saveLog(project, itemB, active.getId(), "storyPoints", "5", "8", Instant.parse("2026-12-02T12:00:00Z"));

        saveLog(project, itemC, active.getId(), "sprintId", null, active.getId().toString(), Instant.parse("2026-12-03T11:00:00Z"));
        saveLog(project, itemC, active.getId(), "storyPoints", null, "2", Instant.parse("2026-12-03T11:00:00Z"));

        MvcResult metricsRes = mockMvc.perform(get("/api/sprints/{id}/metrics", active.getId()).cookie(owner.cookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.initialCommittedPoints").value(10))
                .andExpect(jsonPath("$.velocity").value(5))
                .andExpect(jsonPath("$.averageVelocity").value(20.0))
                .andExpect(jsonPath("$.scopeCreepPercent").value(50.0))
                .andReturn();

        JsonNode body = objectMapper.readTree(metricsRes.getResponse().getContentAsString());
        // Ideal: 10.0, 7.5, 5.0, 2.5, 0.0
        assertThat(body.get("burndownIdeal").get(0).get("value").asDouble()).isEqualTo(10.0);
        assertThat(body.get("burndownIdeal").get(2).get("value").asDouble()).isEqualTo(5.0);
        assertThat(body.get("burndownIdeal").get(4).get("value").asDouble()).isEqualTo(0.0);

        // Real reconstructed from audit_logs:
        // day 0 (Dec 1): 5 + 5 = 10
        // day 1 (Dec 2): 5 + 8 = 13
        // day 2 (Dec 3): (5 + 8 + 2) - 5 = 10
        assertThat(body.get("burndownReal").get(0).get("value").asDouble()).isEqualTo(10.0);
        assertThat(body.get("burndownReal").get(1).get("value").asDouble()).isEqualTo(13.0);
        assertThat(body.get("burndownReal").get(2).get("value").asDouble()).isEqualTo(10.0);
    }

    @Test
    void flowMetricsComputesLeadCycleAndWeeklyThroughput() throws Exception {
        UserSession owner = registerUser("Flow Owner", "flow-" + UUID.randomUUID() + "@example.com");
        String teamId = createTeam(owner.cookie, "Flow Team");
        String projectIdStr = createProject(owner.cookie, teamId, "Flow Proj", "FLW", "KANBAN");
        UUID projectId = UUID.fromString(projectIdStr);
        Project project = projectRepository.findById(projectId).orElseThrow();

        // Item 1: lead = 10h, cycle = 4h, week 2026-W49 (2026-12-01)
        createSavedItem(project, null, "FLW-1", "Done 1", ItemStatus.DONE, 2, false,
                Instant.parse("2026-12-01T00:00:00Z"),
                Instant.parse("2026-12-01T06:00:00Z"),
                Instant.parse("2026-12-01T10:00:00Z"));

        // Item 2: lead = 20h, cycle = 8h, week 2026-W50 (2026-12-08)
        createSavedItem(project, null, "FLW-2", "Done 2", ItemStatus.DONE, 3, false,
                Instant.parse("2026-12-07T14:00:00Z"),
                Instant.parse("2026-12-08T02:00:00Z"),
                Instant.parse("2026-12-08T10:00:00Z"));

        mockMvc.perform(get("/api/projects/{id}/flow-metrics", projectId).cookie(owner.cookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.completedCount").value(2))
                .andExpect(jsonPath("$.leadTimeHours").value(15.0))
                .andExpect(jsonPath("$.cycleTimeHours").value(6.0))
                .andExpect(jsonPath("$.throughputByWeek.length()").value(2))
                .andExpect(jsonPath("$.throughputByWeek[0].week").value("2026-W49"))
                .andExpect(jsonPath("$.throughputByWeek[0].completedCount").value(1))
                .andExpect(jsonPath("$.throughputByWeek[1].week").value("2026-W50"))
                .andExpect(jsonPath("$.throughputByWeek[1].completedCount").value(1));
    }

    @Test
    void notificationsCoverAssignReviewChangesAndInvitationWithReadIsolation() throws Exception {
        UserSession owner = registerUser("Notif Owner", "no-" + UUID.randomUUID() + "@example.com");
        String devEmail = "nd-" + UUID.randomUUID() + "@example.com";
        UserSession dev = registerUser("Notif Dev", devEmail);
        String teamId = createTeam(owner.cookie, "Notif Team");
        String projectId = createProject(owner.cookie, teamId, "Notif Proj", "NTF", "SCRUM");

        // 1. Email invitation emits INVITATION notification
        MvcResult invRes = mockMvc.perform(post("/api/teams/{id}/invitations", teamId)
                        .cookie(owner.cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "type", "EMAIL",
                                "targetEmail", devEmail,
                                "role", "DEV"
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        String invId = objectMapper.readTree(invRes.getResponse().getContentAsString()).get("id").asText();

        mockMvc.perform(post("/api/invitations/accept")
                        .cookie(dev.cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("invitationId", invId))))
                .andExpect(status().isOk());

        // 2. Assigning item emits ASSIGNED notification to dev
        MvcResult itemRes = mockMvc.perform(post("/api/projects/{id}/items", projectId)
                        .cookie(owner.cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", "Tarea Notif",
                                "status", "IN_PROGRESS",
                                "assigneeId", dev.id
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        String itemId = objectMapper.readTree(itemRes.getResponse().getContentAsString()).get("id").asText();

        // 3. Moving to IN_REVIEW emits REVIEW_REQUESTED to owner
        mockMvc.perform(patch("/api/items/{id}/transition", itemId)
                        .cookie(dev.cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("targetStatus", "IN_REVIEW"))))
                .andExpect(status().isOk());

        // 4. Requesting changes (IN_REVIEW -> IN_PROGRESS) emits CHANGES_REQUESTED to dev
        mockMvc.perform(patch("/api/items/{id}/transition", itemId)
                        .cookie(owner.cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("targetStatus", "IN_PROGRESS"))))
                .andExpect(status().isOk());

        MvcResult devNotifsRes = mockMvc.perform(get("/api/notifications").cookie(dev.cookie))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode devNotifs = objectMapper.readTree(devNotifsRes.getResponse().getContentAsString());
        assertThat(devNotifs.size()).isEqualTo(3);
        List<String> devTypes = List.of(
                devNotifs.get(0).get("type").asText(),
                devNotifs.get(1).get("type").asText(),
                devNotifs.get(2).get("type").asText()
        );
        assertThat(devTypes).containsExactlyInAnyOrder("INVITATION", "ASSIGNED", "CHANGES_REQUESTED");

        String notifId = devNotifs.get(0).get("id").asText();

        // Owner cannot mark dev's notification as read -> 404
        mockMvc.perform(patch("/api/notifications/{id}/read", notifId).cookie(owner.cookie))
                .andExpect(status().isNotFound());

        // Dev marks own notification as read -> 200
        mockMvc.perform(patch("/api/notifications/{id}/read", notifId).cookie(dev.cookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isRead").value(true));

        mockMvc.perform(get("/api/notifications").cookie(owner.cookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].type").value("REVIEW_REQUESTED"));
    }

    @Test
    void exportAndImportSupportJsonAndCsv() throws Exception {
        UserSession owner = registerUser("Export Owner", "exp-" + UUID.randomUUID() + "@example.com");
        String teamId = createTeam(owner.cookie, "Export Team");
        String projectId = createProject(owner.cookie, teamId, "Export Proj", "EXP", "KANBAN");

        // Import JSON
        String jsonPayload = """
                [
                  {"title": "Importada JSON 1", "type": "STORY", "status": "TODO", "storyPoints": 5, "priority": "HIGH", "keywords": ["api", "rest"]},
                  {"title": "Importada JSON 2", "type": "BUG", "status": "BACKLOG", "storyPoints": 2, "priority": "LOW"}
                ]
                """;
        mockMvc.perform(post("/api/projects/{id}/import", projectId)
                        .cookie(owner.cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.importedCount").value(2));

        // Import CSV (includes formula injection payload + multi-line quoted field)
        String csvPayload = "title,description,type,status,storyPoints,priority,keywords\n"
                + "\"Tarea CSV, con coma\",\"Linea 1\nLinea 2\",TASK,IN_PROGRESS,3,MEDIUM,csv;import\n"
                + "\"=SUM(A1:A2)\",,TASK,TODO,1,LOW,formula\n";
        mockMvc.perform(post("/api/projects/{id}/import", projectId)
                        .cookie(owner.cookie)
                        .contentType("text/csv")
                        .content(csvPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.importedCount").value(2));

        // Export JSON
        mockMvc.perform(get("/api/projects/{id}/export", projectId)
                        .param("format", "json")
                        .cookie(owner.cookie))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.length()").value(4))
                .andExpect(jsonPath("$[?(@.title == 'Tarea CSV, con coma')].description").value(org.hamcrest.Matchers.hasItem("Linea 1\nLinea 2")));

        // Export CSV
        MvcResult csvRes = mockMvc.perform(get("/api/projects/{id}/export", projectId)
                        .param("format", "csv")
                        .cookie(owner.cookie))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/csv"))
                .andReturn();
        assertThat(csvRes.getResponse().getContentAsString())
                .contains("itemKey,title,description,type,status,storyPoints,priority,keywords,isBlocked,blockReason")
                .contains("\"Tarea CSV, con coma\"")
                .contains("'=SUM(A1:A2)");
    }

    @Test
    void demoDataSeederIsIdempotent() {
        DemoDataSeeder seeder = new DemoDataSeeder(
                userRepository, teamRepository, teamMemberRepository, teamInvitationRepository,
                projectRepository, sprintRepository, backlogItemRepository, checklistItemRepository,
                taskCommentRepository, auditLogRepository, calendarEventRepository,
                retrospectiveNoteRepository, gitHubCommitLinkRepository, notificationService, passwordEncoder
        );

        seeder.run();
        long teamsAfterFirst = teamRepository.count();
        long projectsAfterFirst = projectRepository.count();
        long sprintsAfterFirst = sprintRepository.count();
        long itemsAfterFirst = backlogItemRepository.count();
        long commitLinksAfterFirst = gitHubCommitLinkRepository.count();

        assertThat(gitHubCommitLinkRepository.findAll())
                .extracting(com.agileorganizer.github.GitHubCommitLink::getStatus)
                .containsExactlyInAnyOrder(
                        com.agileorganizer.github.CommitLinkStatus.LINKED,
                        com.agileorganizer.github.CommitLinkStatus.SUGGESTED
                );

        // Running twice must NOT duplicate anything
        seeder.run();
        assertThat(teamRepository.count()).isEqualTo(teamsAfterFirst);
        assertThat(projectRepository.count()).isEqualTo(projectsAfterFirst);
        assertThat(sprintRepository.count()).isEqualTo(sprintsAfterFirst);
        assertThat(backlogItemRepository.count()).isEqualTo(itemsAfterFirst);
        assertThat(gitHubCommitLinkRepository.count()).isEqualTo(commitLinksAfterFirst);
    }

    private BacklogItem createSavedItem(Project project, UUID sprintId, String key, String title,
                                        ItemStatus status, Integer points, boolean addedAfterStart,
                                        Instant createdAt, Instant startedAt, Instant completedAt) {
        BacklogItem item = new BacklogItem();
        item.setProject(project);
        item.setSprintId(sprintId);
        item.setItemKey(key);
        item.setTitle(title);
        item.setStatus(status);
        item.setStoryPoints(points);
        item.setAddedAfterSprintStart(addedAfterStart);
        item.setCreatedAt(createdAt);
        item.setStartedAt(startedAt);
        item.setCompletedAt(completedAt);
        return backlogItemRepository.save(item);
    }

    private void saveLog(Project project, BacklogItem item, UUID sprintId, String field,
                         String oldVal, String newVal, Instant at) {
        AuditLog entry = new AuditLog();
        entry.setProject(project);
        entry.setItem(item);
        entry.setSprintId(sprintId);
        entry.setField(field);
        entry.setOldValue(oldVal);
        entry.setNewValue(newVal);
        entry.setCreatedAt(at);
        auditLogRepository.save(entry);
    }

    private UserSession registerUser(String name, String email) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", name,
                                "email", email,
                                "password", "password123"
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        return new UserSession(result.getResponse().getCookie("ao_session"), body.get("id").asText());
    }

    private String createTeam(Cookie cookie, String name) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/teams")
                        .cookie(cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("name", name))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asText();
    }

    private String createProject(Cookie cookie, String teamId, String name, String key, String methodology) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/teams/{id}/projects", teamId)
                        .cookie(cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", name,
                                "projectKey", key,
                                "methodology", methodology,
                                "useBasicTemplate", false
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asText();
    }

    private record UserSession(Cookie cookie, String id) {
    }
}
