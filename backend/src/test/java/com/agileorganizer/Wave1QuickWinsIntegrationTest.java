package com.agileorganizer;

import com.agileorganizer.item.BacklogItem;
import com.agileorganizer.item.BacklogItemRepository;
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

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class Wave1QuickWinsIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private BacklogItemRepository backlogItemRepository;

    @Test
    void myWorkAggregatesCrossProjectTasksReviewsAndBlocksWithIsolation() throws Exception {
        UserSession owner = register("Owner W1", "w1-owner-" + UUID.randomUUID() + "@test.local");
        UserSession dev = register("Dev W1", "w1-dev-" + UUID.randomUUID() + "@test.local");
        UserSession outsider = register("Out W1", "w1-out-" + UUID.randomUUID() + "@test.local");

        String teamId = createTeam(owner.cookie, "Wave1 Team");
        String code = createInvitationCode(owner.cookie, teamId, "DEV");
        acceptInvitation(dev.cookie, code);

        String projectA = createProject(owner.cookie, teamId, "Alpha", "ALP");
        String projectB = createProject(owner.cookie, teamId, "Beta", "BET");

        // Overdue task assigned to owner in project A
        String overdueId = createItem(owner.cookie, projectA, "Overdue Task", "TODO", owner.userId,
                Instant.now().minus(Duration.ofHours(5)));

        // In-progress blocker assigned to owner in project B
        String blockerId = createItem(owner.cookie, projectB, "Blocker Task", "IN_PROGRESS", owner.userId, null);
        String dependentId = createItem(owner.cookie, projectB, "Dependent Task", "TODO", dev.userId, null);
        mockMvc.perform(post("/api/items/{id}/dependencies", dependentId)
                        .cookie(owner.cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("dependsOnItemId", blockerId))))
                .andExpect(status().isCreated());

        // Task assigned to dev in IN_REVIEW -> should show in owner's awaitingMyReview
        String reviewId = createItem(owner.cookie, projectA, "Needs Review", "IN_PROGRESS", dev.userId, null);
        mockMvc.perform(patch("/api/items/{id}/transition", reviewId)
                        .cookie(dev.cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("targetStatus", "IN_REVIEW"))))
                .andExpect(status().isOk());

        // Owner sees all sections properly populated
        mockMvc.perform(get("/api/users/me/work").cookie(owner.cookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.overdueAndDueToday", hasSize(1)))
                .andExpect(jsonPath("$.overdueAndDueToday[0].id").value(overdueId))
                .andExpect(jsonPath("$.inProgress", hasSize(1)))
                .andExpect(jsonPath("$.inProgress[0].id").value(blockerId))
                .andExpect(jsonPath("$.blockingOthers", hasSize(1)))
                .andExpect(jsonPath("$.blockingOthers[0].blockingCount").value(1))
                .andExpect(jsonPath("$.awaitingMyReview", hasSize(1)))
                .andExpect(jsonPath("$.awaitingMyReview[0].id").value(reviewId));

        // Outsider sees empty inbox (multi-tenant isolation)
        mockMvc.perform(get("/api/users/me/work").cookie(outsider.cookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.overdueAndDueToday", hasSize(0)))
                .andExpect(jsonPath("$.inProgress", hasSize(0)))
                .andExpect(jsonPath("$.awaitingMyReview", hasSize(0)))
                .andExpect(jsonPath("$.blockingOthers", hasSize(0)))
                .andExpect(jsonPath("$.assignedUpNext", hasSize(0)));
    }

    @Test
    void projectHealthComputesScoreAgingWipBlockedAndEnforcesAccessControl() throws Exception {
        UserSession owner = register("Owner H", "w1-howner-" + UUID.randomUUID() + "@test.local");
        UserSession outsider = register("Out H", "w1-hout-" + UUID.randomUUID() + "@test.local");

        String teamId = createTeam(owner.cookie, "Health Team");
        String projectId = createProject(owner.cookie, teamId, "Health Proj", "HLT");

        // Outsider gets 403
        mockMvc.perform(get("/api/projects/{projectId}/health", projectId).cookie(outsider.cookie))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_TEAM_MEMBER"));

        // Healthy baseline
        mockMvc.perform(get("/api/projects/{projectId}/health", projectId).cookie(owner.cookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("HEALTHY"))
                .andExpect(jsonPath("$.score").value(100))
                .andExpect(jsonPath("$.agingWipCount").value(0))
                .andExpect(jsonPath("$.blockedCount").value(0));

        // Create 1 blocked task + 1 aging task in IN_PROGRESS (>5 days old)
        String blockedId = createItem(owner.cookie, projectId, "Stuck API", "TODO", owner.userId, null);
        mockMvc.perform(patch("/api/items/{id}", blockedId)
                        .cookie(owner.cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "isBlocked", true,
                                "blockReason", "Waiting for credentials"
                        ))))
                .andExpect(status().isOk());

        String agingId = createItem(owner.cookie, projectId, "Old Refactor", "IN_PROGRESS", owner.userId, null);
        BacklogItem agingEntity = backlogItemRepository.findById(UUID.fromString(agingId)).orElseThrow();
        agingEntity.setStatusChangedAt(Instant.now().minus(Duration.ofDays(5)));
        backlogItemRepository.saveAndFlush(agingEntity);

        // Score = 100 - 12 (1 blocked) - 10 (1 aging) = 78 -> AT_RISK
        mockMvc.perform(get("/api/projects/{projectId}/health", projectId).cookie(owner.cookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("AT_RISK"))
                .andExpect(jsonPath("$.score").value(78))
                .andExpect(jsonPath("$.blockedCount").value(1))
                .andExpect(jsonPath("$.agingWipCount").value(1))
                .andExpect(jsonPath("$.agingItems[0].itemId").value(agingId))
                .andExpect(jsonPath("$.agingItems[0].ageDays").value(5));
    }

    @Test
    void icalFeedReturnsValidVCalendarAndSupportsTokenRegeneration() throws Exception {
        UserSession owner = register("Owner Cal", "w1-cal-" + UUID.randomUUID() + "@test.local");
        String teamId = createTeam(owner.cookie, "Cal Team");
        String projectId = createProject(owner.cookie, teamId, "Cal Proj", "CAL");

        Instant start = Instant.now().plus(Duration.ofDays(2));
        Instant end = start.plus(Duration.ofHours(1));
        mockMvc.perform(post("/api/projects/{projectId}/events", projectId)
                        .cookie(owner.cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", "Sprint Review Sync",
                                "type", "REVIEW",
                                "startAt", start.toString(),
                                "endAt", end.toString(),
                                "recurrenceRule", "NONE"
                        ))))
                .andExpect(status().isCreated());

        createItem(owner.cookie, projectId, "Deliver iCal Feature", "TODO", owner.userId,
                Instant.now().plus(Duration.ofDays(4)));

        // Get or create token
        MvcResult tokenRes = mockMvc.perform(get("/api/calendar/ical-token").cookie(owner.cookie))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode tokenJson = objectMapper.readTree(tokenRes.getResponse().getContentAsString());
        String token1 = tokenJson.get("token").asText();
        String feedPath1 = tokenJson.get("feedPath").asText();

        // Public feed endpoint works WITHOUT cookie
        mockMvc.perform(get(feedPath1))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/calendar"))
                .andExpect(content().string(containsString("BEGIN:VCALENDAR")))
                .andExpect(content().string(containsString("BEGIN:VEVENT")))
                .andExpect(content().string(containsString("Sprint Review Sync")))
                .andExpect(content().string(containsString("Deliver iCal Feature")))
                .andExpect(content().string(containsString("END:VCALENDAR")));

        // Regenerate invalidates old token and issues new working token
        MvcResult regenRes = mockMvc.perform(post("/api/calendar/ical-token/regenerate").cookie(owner.cookie))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode regenJson = objectMapper.readTree(regenRes.getResponse().getContentAsString());
        String token2 = regenJson.get("token").asText();
        String feedPath2 = regenJson.get("feedPath").asText();

        assertNotEquals(token1, token2);

        mockMvc.perform(get(feedPath1))
                .andExpect(status().isNotFound());

        mockMvc.perform(get(feedPath2))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("BEGIN:VCALENDAR")));
    }

    @Test
    void projectHealthLocalizesSignalsForEnglishAndFrenchAndDefaultsToSpanish() throws Exception {
        UserSession owner = register("Owner L10n", "l10n-owner-" + UUID.randomUUID() + "@test.local");
        String teamId = createTeam(owner.cookie, "L10n Team");
        String projectId = createProject(owner.cookie, teamId, "L10n Proj", "L10");

        String blockedId = createItem(owner.cookie, projectId, "Blocked Item", "TODO", owner.userId, null);
        mockMvc.perform(patch("/api/items/{id}", blockedId)
                        .cookie(owner.cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "isBlocked", true,
                                "blockReason", "Waiting"
                        ))))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/projects/{projectId}/health", projectId)
                        .cookie(owner.cookie)
                        .header("Accept-Language", "en"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.signals[0].title").value("1 blocked task"));

        mockMvc.perform(get("/api/projects/{projectId}/health", projectId)
                        .cookie(owner.cookie)
                        .header("Accept-Language", "fr"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.signals[0].title").value("1 tâche bloquée"));

        mockMvc.perform(get("/api/projects/{projectId}/health", projectId)
                        .cookie(owner.cookie)
                        .header("Accept-Language", "es"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.signals[0].title").value("1 tarea bloqueada"));
    }

    // Helpers
    private record UserSession(String userId, Cookie cookie) {}

    private UserSession register(String name, String email) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", name,
                                "email", email,
                                "password", "pass1234"
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode json = objectMapper.readTree(res.getResponse().getContentAsString());
        Cookie cookie = res.getResponse().getCookie("ao_session");
        return new UserSession(json.get("id").asText(), cookie);
    }

    private String createTeam(Cookie cookie, String name) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/teams")
                        .cookie(cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("name", name))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asText();
    }

    private String createInvitationCode(Cookie cookie, String teamId, String role) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/teams/{teamId}/invitations", teamId)
                        .cookie(cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "type", "CODE",
                                "role", role
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("code").asText();
    }

    private void acceptInvitation(Cookie cookie, String code) throws Exception {
        mockMvc.perform(post("/api/invitations/accept")
                        .cookie(cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("code", code))))
                .andExpect(status().isOk());
    }

    private String createProject(Cookie cookie, String teamId, String name, String key) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/teams/{teamId}/projects", teamId)
                        .cookie(cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", name,
                                "projectKey", key,
                                "methodology", "KANBAN",
                                "useBasicTemplate", false
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asText();
    }

    private String createItem(Cookie cookie, String projectId, String title, String status,
                              String assigneeId, Instant scheduledEnd) throws Exception {
        Map<String, Object> body = new java.util.HashMap<>();
        body.put("title", title);
        body.put("status", status);
        body.put("assigneeId", assigneeId);
        if (scheduledEnd != null) {
            body.put("scheduledStart", scheduledEnd.minus(Duration.ofHours(1)).toString());
            body.put("scheduledEnd", scheduledEnd.toString());
        }
        MvcResult res = mockMvc.perform(post("/api/projects/{projectId}/items", projectId)
                        .cookie(cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asText();
    }
}
