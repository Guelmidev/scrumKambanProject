package com.agileorganizer;

import com.agileorganizer.calendar.CalendarEvent;
import com.agileorganizer.calendar.CalendarRecurrenceExpander;
import com.agileorganizer.calendar.RecurrenceRule;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class DomainEdgeCaseAndIntegrityTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private CalendarRecurrenceExpander recurrenceExpander;

    // -----------------------------------------------------------------------
    // 1. Optimistic locking (@Version) on transition
    // -----------------------------------------------------------------------

    @Test
    void transitionWithStaleVersionReturns409AndCurrentVersionIncrements() throws Exception {
        Fixture f = setupScrumFixture();
        String itemId = createItem(f.ownerCookie, f.projectId, "Versioned Task", "TODO", null, 3, f.devId);

        int v0 = getItemJson(f.ownerCookie, itemId).get("version").asInt();

        // Stale version rejected with 409 CONCURRENT_MODIFICATION
        mockMvc.perform(patch("/api/items/{id}/transition", itemId)
                        .cookie(f.devCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "targetStatus", "IN_PROGRESS",
                                "version", v0 - 1
                        ))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONCURRENT_MODIFICATION"));

        // Matching version succeeds and increments version
        MvcResult okRes = mockMvc.perform(patch("/api/items/{id}/transition", itemId)
                        .cookie(f.devCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "targetStatus", "IN_PROGRESS",
                                "version", v0
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"))
                .andReturn();
        int v1 = objectMapper.readTree(okRes.getResponse().getContentAsString()).get("version").asInt();
        assertTrue(v1 > v0, "Expected version to increment after transition");

        // Reusing old v0 now fails
        mockMvc.perform(patch("/api/items/{id}/transition", itemId)
                        .cookie(f.devCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "targetStatus", "IN_REVIEW",
                                "version", v0
                        ))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONCURRENT_MODIFICATION"));
    }

    // -----------------------------------------------------------------------
    // 2. WIP limits, methodologies, approvalMode, RBAC transitions
    // -----------------------------------------------------------------------

    @Test
    void kanbanInReviewWipLimitEnforcedAtBoundary() throws Exception {
        UserSession owner = registerUser("Kanban Owner", "kb-owner-" + UUID.randomUUID() + "@example.com");
        String teamId = createTeam(owner.cookie, "Kanban Team");
        String projectId = createProject(owner.cookie, teamId, "Kanban Proj", "KBN", "KANBAN");

        mockMvc.perform(patch("/api/projects/{id}/settings", projectId)
                        .cookie(owner.cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("wipReviewLimit", 1))))
                .andExpect(status().isOk());

        createItem(owner.cookie, projectId, "Review 1", "IN_REVIEW", null, null, null);
        String item2 = createItem(owner.cookie, projectId, "In Progress 2", "IN_PROGRESS", null, null, null);

        mockMvc.perform(patch("/api/items/{id}/transition", item2)
                        .cookie(owner.cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("targetStatus", "IN_REVIEW"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("WIP_LIMIT_EXCEEDED"))
                .andExpect(jsonPath("$.details.column").value("IN_REVIEW"))
                .andExpect(jsonPath("$.details.current").value(1))
                .andExpect(jsonPath("$.details.limit").value(1));
    }

    @Test
    void simpleMethodologyWithReviewEnabledAndPoRbacTransitions() throws Exception {
        UserSession owner = registerUser("Owner", "sr-owner-" + UUID.randomUUID() + "@example.com");
        UserSession po = registerUser("PO", "sr-po-" + UUID.randomUUID() + "@example.com");
        UserSession dev = registerUser("Dev", "sr-dev-" + UUID.randomUUID() + "@example.com");
        String teamId = createTeam(owner.cookie, "Simple Review Team");
        inviteAndAccept(owner.cookie, teamId, po.cookie, "PO");
        inviteAndAccept(owner.cookie, teamId, dev.cookie, "DEV");

        String projectId = createProject(owner.cookie, teamId, "Simple Review", "SMR", "SIMPLE");
        mockMvc.perform(patch("/api/projects/{id}/settings", projectId)
                        .cookie(owner.cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "simpleUseInReview", true,
                                "approvalMode", "PO_SM"
                        ))))
                .andExpect(status().isOk());

        String itemId = createItem(owner.cookie, projectId, "Backlog Item", "BACKLOG", null, 2, dev.id);

        // PO can move BACKLOG -> TODO
        mockMvc.perform(patch("/api/items/{id}/transition", itemId)
                        .cookie(po.cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("targetStatus", "TODO"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("TODO"));

        // PO cannot move TODO -> IN_PROGRESS
        mockMvc.perform(patch("/api/items/{id}/transition", itemId)
                        .cookie(po.cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("targetStatus", "IN_PROGRESS"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN_ROLE"));

        // DEV moves TODO -> IN_PROGRESS -> IN_REVIEW
        mockMvc.perform(patch("/api/items/{id}/transition", itemId)
                        .cookie(dev.cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("targetStatus", "IN_PROGRESS"))))
                .andExpect(status().isOk());
        mockMvc.perform(patch("/api/items/{id}/transition", itemId)
                        .cookie(dev.cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("targetStatus", "IN_REVIEW"))))
                .andExpect(status().isOk());

        // DEV cannot approve to DONE in PO_SM mode
        mockMvc.perform(patch("/api/items/{id}/transition", itemId)
                        .cookie(dev.cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("targetStatus", "DONE"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN_ROLE"));

        // PO can approve to DONE in PO_SM mode
        mockMvc.perform(patch("/api/items/{id}/transition", itemId)
                        .cookie(po.cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("targetStatus", "DONE"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DONE"));
    }

    // -----------------------------------------------------------------------
    // 3. Item dependency edge cases
    // -----------------------------------------------------------------------

    @Test
    void dependencySelfCycleCrossProjectAndSoftDeleteBlocker() throws Exception {
        Fixture f = setupScrumFixture();
        String otherProjectId = createProject(f.ownerCookie, f.teamId, "Other Proj", "OTH", "SCRUM");

        String itemA = createItem(f.ownerCookie, f.projectId, "Task A", "TODO", null, 2, null);
        String itemB = createItem(f.ownerCookie, f.projectId, "Task B", "TODO", null, 3, null);
        String itemC = createItem(f.ownerCookie, f.projectId, "Task C", "TODO", null, 5, null);
        String otherItem = createItem(f.ownerCookie, otherProjectId, "Other Task", "TODO", null, 1, null);

        // Self-dependency -> 400
        mockMvc.perform(post("/api/items/{id}/dependencies", itemA)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("dependsOnItemId", itemA))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        // Cross-project dependency -> 400
        mockMvc.perform(post("/api/items/{id}/dependencies", itemA)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("dependsOnItemId", otherItem))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        // A depends on B, B depends on C
        mockMvc.perform(post("/api/items/{id}/dependencies", itemA)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("dependsOnItemId", itemB))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.blockedBy.length()").value(1));

        // Duplicate dependency is idempotent
        mockMvc.perform(post("/api/items/{id}/dependencies", itemA)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("dependsOnItemId", itemB))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.blockedBy.length()").value(1));

        mockMvc.perform(post("/api/items/{id}/dependencies", itemB)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("dependsOnItemId", itemC))))
                .andExpect(status().isCreated());

        // Direct 2-node cycle B -> A rejected
        mockMvc.perform(post("/api/items/{id}/dependencies", itemB)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("dependsOnItemId", itemA))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("DEPENDENCY_CYCLE"));

        // Indirect 3-node cycle C -> A rejected
        mockMvc.perform(post("/api/items/{id}/dependencies", itemC)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("dependsOnItemId", itemA))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("DEPENDENCY_CYCLE"));

        // Soft-deleting blocker B removes it from A's active blockedBy list
        mockMvc.perform(delete("/api/items/{id}", itemB).cookie(f.ownerCookie))
                .andExpect(status().isNoContent());

        JsonNode aAfter = getItemJson(f.ownerCookie, itemA);
        assertEquals(0, aAfter.get("blockedBy").size());
        assertEquals(0, aAfter.get("openBlockerCount").asInt());
    }

    // -----------------------------------------------------------------------
    // 4. Sprint lifecycle & carry-over edge cases
    // -----------------------------------------------------------------------

    @Test
    void sprintCarryOverSelfOrClosedAndActiveDatesImmutableAndDeletePlanned() throws Exception {
        Fixture f = setupScrumFixture();

        String s1 = createSprint(f.smCookie, f.projectId, "Sprint 1", "Goal 1", "2026-10-01", "2026-10-14");
        String s2 = createSprint(f.smCookie, f.projectId, "Sprint 2", "Goal 2", "2026-10-15", "2026-10-28");
        String plannedItem = createItem(f.ownerCookie, f.projectId, "Planned Task", "TODO", s2, 3, null);

        // Deleting a PLANNED sprint returns its items to BACKLOG
        mockMvc.perform(delete("/api/sprints/{id}", s2).cookie(f.smCookie))
                .andExpect(status().isNoContent());
        JsonNode returnedItem = getItemJson(f.ownerCookie, plannedItem);
        assertTrue(returnedItem.get("sprintId").isNull());
        assertEquals("BACKLOG", returnedItem.get("status").asText());

        // Start Sprint 1
        createItem(f.ownerCookie, f.projectId, "Active Task", "IN_PROGRESS", s1, 5, null);
        mockMvc.perform(post("/api/sprints/{id}/start", s1).cookie(f.smCookie))
                .andExpect(status().isOk());

        // Updating dates of ACTIVE sprint -> 409 SPRINT_ACTIVE_DATES_IMMUTABLE
        mockMvc.perform(patch("/api/sprints/{id}", s1)
                        .cookie(f.smCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("endDate", "2026-10-20"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SPRINT_ACTIVE_DATES_IMMUTABLE"));

        // Deleting ACTIVE sprint -> 409 INVALID_TRANSITION
        mockMvc.perform(delete("/api/sprints/{id}", s1).cookie(f.smCookie))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_TRANSITION"));

        // Close Sprint 1 with carryOverTarget=SPRINT pointing to itself -> 400 INVALID_CARRY_OVER
        mockMvc.perform(post("/api/sprints/{id}/close", s1)
                        .cookie(f.smCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "carryOverTarget", "SPRINT",
                                "nextSprintId", s1
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_CARRY_OVER"));

        // Close Sprint 1 to BACKLOG succeeds
        mockMvc.perform(post("/api/sprints/{id}/close", s1)
                        .cookie(f.smCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("carryOverTarget", "BACKLOG"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"));

        // Start Sprint 3 and try closing it into CLOSED Sprint 1 -> 400 INVALID_CARRY_OVER
        String s3 = createSprint(f.smCookie, f.projectId, "Sprint 3", "Goal 3", "2026-11-01", "2026-11-14");
        createItem(f.ownerCookie, f.projectId, "S3 Task", "TODO", s3, 2, null);
        mockMvc.perform(post("/api/sprints/{id}/start", s3).cookie(f.smCookie))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/sprints/{id}/close", s3)
                        .cookie(f.smCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "carryOverTarget", "SPRINT",
                                "nextSprintId", s1
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_CARRY_OVER"));
    }

    // -----------------------------------------------------------------------
    // 5. Calendar recurrence expansion edge cases
    // -----------------------------------------------------------------------

    @Test
    void calendarRecurrenceExpanderHandlesEdgeCases() {
        // Negative duration returns empty
        CalendarEvent negative = new CalendarEvent();
        negative.setStartAt(Instant.parse("2026-06-10T10:00:00Z"));
        negative.setEndAt(Instant.parse("2026-06-10T09:00:00Z"));
        negative.setRecurrenceRule(RecurrenceRule.DAILY);
        assertTrue(recurrenceExpander.expand(
                negative,
                Instant.parse("2026-06-01T00:00:00Z"),
                Instant.parse("2026-06-20T00:00:00Z")
        ).isEmpty());

        // recurrenceUntil before baseStart returns empty
        CalendarEvent pastUntil = new CalendarEvent();
        pastUntil.setStartAt(Instant.parse("2026-06-10T09:00:00Z"));
        pastUntil.setEndAt(Instant.parse("2026-06-10T10:00:00Z"));
        pastUntil.setRecurrenceRule(RecurrenceRule.DAILY);
        pastUntil.setRecurrenceUntil(LocalDate.of(2026, 6, 5));
        assertTrue(recurrenceExpander.expand(
                pastUntil,
                Instant.parse("2026-06-01T00:00:00Z"),
                Instant.parse("2026-06-20T00:00:00Z")
        ).isEmpty());

        // WEEKDAYS skips Saturday (2026-06-13) and Sunday (2026-06-14)
        CalendarEvent weekdays = new CalendarEvent();
        weekdays.setStartAt(Instant.parse("2026-06-12T09:00:00Z")); // Friday
        weekdays.setEndAt(Instant.parse("2026-06-12T09:30:00Z"));
        weekdays.setRecurrenceRule(RecurrenceRule.WEEKDAYS);
        var wdOcc = recurrenceExpander.expand(
                weekdays,
                Instant.parse("2026-06-12T00:00:00Z"),
                Instant.parse("2026-06-15T23:59:59Z")
        );
        assertEquals(2, wdOcc.size());
        assertEquals(Instant.parse("2026-06-12T09:00:00Z"), wdOcc.get(0).startAt());
        assertEquals(Instant.parse("2026-06-15T09:00:00Z"), wdOcc.get(1).startAt());

        // WEEKLY starting Wednesday emits Wednesdays only
        CalendarEvent weekly = new CalendarEvent();
        weekly.setStartAt(Instant.parse("2026-06-03T14:00:00Z")); // Wednesday
        weekly.setEndAt(Instant.parse("2026-06-03T15:00:00Z"));
        weekly.setRecurrenceRule(RecurrenceRule.WEEKLY);
        weekly.setRecurrenceUntil(LocalDate.of(2026, 6, 17));
        var wkOcc = recurrenceExpander.expand(
                weekly,
                Instant.parse("2026-06-01T00:00:00Z"),
                Instant.parse("2026-06-30T23:59:59Z")
        );
        assertEquals(3, wkOcc.size());
        assertEquals(Instant.parse("2026-06-03T14:00:00Z"), wkOcc.get(0).startAt());
        assertEquals(Instant.parse("2026-06-10T14:00:00Z"), wkOcc.get(1).startAt());
        assertEquals(Instant.parse("2026-06-17T14:00:00Z"), wkOcc.get(2).startAt());

        // NONE outside range returns empty
        CalendarEvent single = new CalendarEvent();
        single.setStartAt(Instant.parse("2026-06-01T08:00:00Z"));
        single.setEndAt(Instant.parse("2026-06-01T09:00:00Z"));
        single.setRecurrenceRule(RecurrenceRule.NONE);
        assertTrue(recurrenceExpander.expand(
                single,
                Instant.parse("2026-06-02T00:00:00Z"),
                Instant.parse("2026-06-10T00:00:00Z")
        ).isEmpty());
    }

    // -----------------------------------------------------------------------
    // 6. Project export/import round-trip fidelity & invalid payloads
    // -----------------------------------------------------------------------

    @Test
    void exportImportRoundTripJsonAndCsvAndInvalidPayloads() throws Exception {
        Fixture f = setupScrumFixture();
        String targetProjectId = createProject(f.ownerCookie, f.teamId, "Target Proj", "TGT", "SCRUM");

        // Seed an item with rich fields
        mockMvc.perform(post("/api/projects/{id}/items", f.projectId)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", "Exported Story",
                                "description", "Detailed desc, with comma",
                                "type", "STORY",
                                "status", "TODO",
                                "priority", "HIGH",
                                "storyPoints", 8,
                                "keywords", List.of("api", "export")
                        ))))
                .andExpect(status().isCreated());

        // Export JSON
        MvcResult jsonExport = mockMvc.perform(get("/api/projects/{id}/export", f.projectId)
                        .cookie(f.ownerCookie)
                        .param("format", "json"))
                .andExpect(status().isOk())
                .andReturn();
        String exportedJson = jsonExport.getResponse().getContentAsString();

        // Import JSON into targetProject
        mockMvc.perform(post("/api/projects/{id}/import", targetProjectId)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(exportedJson))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.importedCount").value(1))
                .andExpect(jsonPath("$.items[0].title").value("Exported Story"))
                .andExpect(jsonPath("$.items[0].storyPoints").value(8))
                .andExpect(jsonPath("$.items[0].priority").value("HIGH"))
                .andExpect(jsonPath("$.items[0].type").value("STORY"))
                .andExpect(jsonPath("$.items[0].keywords[0]").value("api"));

        // Export CSV & re-import
        MvcResult csvExport = mockMvc.perform(get("/api/projects/{id}/export", f.projectId)
                        .cookie(f.ownerCookie)
                        .param("format", "csv"))
                .andExpect(status().isOk())
                .andReturn();
        String exportedCsv = csvExport.getResponse().getContentAsString();

        mockMvc.perform(post("/api/projects/{id}/import", targetProjectId)
                        .cookie(f.ownerCookie)
                        .contentType("text/csv")
                        .content(exportedCsv))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.importedCount").value(1))
                .andExpect(jsonPath("$.items[0].title").value("Exported Story"))
                .andExpect(jsonPath("$.items[0].description").value("Detailed desc, with comma"));

        // Unsupported export format -> 400
        mockMvc.perform(get("/api/projects/{id}/export", f.projectId)
                        .cookie(f.ownerCookie)
                        .param("format", "xml"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        // Empty body -> 400
        mockMvc.perform(post("/api/projects/{id}/import", targetProjectId)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("   "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        // Invalid Fibonacci storyPoints -> 400
        mockMvc.perform(post("/api/projects/{id}/import", targetProjectId)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("[{\"title\":\"Bad SP\",\"storyPoints\":4}]"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        // Blank title -> 400
        mockMvc.perform(post("/api/projects/{id}/import", targetProjectId)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("[{\"title\":\"  \"}]"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        // Invalid enum -> 400
        mockMvc.perform(post("/api/projects/{id}/import", targetProjectId)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("[{\"title\":\"Bad Enum\",\"priority\":\"EXTREME\"}]"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        // Malformed JSON -> 400
        mockMvc.perform(post("/api/projects/{id}/import", targetProjectId)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{not-valid-json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    // -----------------------------------------------------------------------
    // Helpers
    // -----------------------------------------------------------------------

    private Fixture setupScrumFixture() throws Exception {
        UserSession owner = registerUser("Owner", "de-owner-" + UUID.randomUUID() + "@example.com");
        UserSession sm = registerUser("SM", "de-sm-" + UUID.randomUUID() + "@example.com");
        UserSession dev = registerUser("Dev", "de-dev-" + UUID.randomUUID() + "@example.com");
        String teamId = createTeam(owner.cookie, "Edge Case Team");
        inviteAndAccept(owner.cookie, teamId, sm.cookie, "SM");
        inviteAndAccept(owner.cookie, teamId, dev.cookie, "DEV");
        String projectId = createProject(owner.cookie, teamId, "Edge Case Proj", "EDG", "SCRUM");
        return new Fixture(owner.cookie, sm.cookie, dev.cookie, dev.id, teamId, projectId);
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

    private void inviteAndAccept(Cookie ownerCookie, String teamId, Cookie inviteeCookie, String role) throws Exception {
        MvcResult invRes = mockMvc.perform(post("/api/teams/{id}/invitations", teamId)
                        .cookie(ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("type", "CODE", "role", role))))
                .andExpect(status().isCreated())
                .andReturn();
        String code = objectMapper.readTree(invRes.getResponse().getContentAsString()).get("code").asText();
        mockMvc.perform(post("/api/invitations/accept")
                        .cookie(inviteeCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("code", code))))
                .andExpect(status().isOk());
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

    private String createSprint(Cookie cookie, String projectId, String name, String goal, String start, String end) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/projects/{id}/sprints", projectId)
                        .cookie(cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", name,
                                "goal", goal,
                                "startDate", start,
                                "endDate", end
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asText();
    }

    private String createItem(Cookie cookie, String projectId, String title, String status,
                              String sprintId, Integer points, String assigneeId) throws Exception {
        var payload = new LinkedHashMap<String, Object>();
        payload.put("title", title);
        payload.put("status", status);
        if (sprintId != null) payload.put("sprintId", sprintId);
        if (points != null) payload.put("storyPoints", points);
        if (assigneeId != null) payload.put("assigneeId", assigneeId);
        MvcResult res = mockMvc.perform(post("/api/projects/{id}/items", projectId)
                        .cookie(cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asText();
    }

    private JsonNode getItemJson(Cookie cookie, String itemId) throws Exception {
        MvcResult res = mockMvc.perform(get("/api/items/{id}", itemId).cookie(cookie))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString());
    }

    private record UserSession(Cookie cookie, String id) {
    }

    private record Fixture(Cookie ownerCookie, Cookie smCookie, Cookie devCookie, String devId, String teamId, String projectId) {
    }
}
