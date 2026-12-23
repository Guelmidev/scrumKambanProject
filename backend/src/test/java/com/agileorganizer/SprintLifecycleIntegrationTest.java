package com.agileorganizer;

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

import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class SprintLifecycleIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void ca01_invalidSprintStartReturns422AndActiveSprintExistsReturns409() throws Exception {
        Fixture f = setupScrumFixture();

        // 1. Sprint without goal and without items -> 422 SPRINT_INVALID_START
        String emptySprintId = createSprint(f.smCookie, f.projectId, "Sprint No Goal", "",
                "2026-12-01", "2026-12-15");
        mockMvc.perform(post("/api/sprints/{id}/start", emptySprintId).cookie(f.smCookie))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("SPRINT_INVALID_START"))
                .andExpect(jsonPath("$.actionHint").isNotEmpty());

        // Verify sprint remains PLANNED
        mockMvc.perform(get("/api/projects/{id}/sprints", f.projectId).cookie(f.smCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].status").value("PLANNED"));

        // 2. Sprint with goal & invalid dates (endDate <= startDate) -> 422
        String badDateSprintId = createSprint(f.smCookie, f.projectId, "Bad Dates", "Goal OK",
                "2026-12-15", "2026-12-15");
        createItem(f.ownerCookie, f.projectId, "Estimated Task", "TODO", badDateSprintId, 3);
        mockMvc.perform(post("/api/sprints/{id}/start", badDateSprintId).cookie(f.smCookie))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("SPRINT_INVALID_START"));

        // 3. Sprint with valid goal & dates but unestimated item -> 422
        String unestimatedSprintId = createSprint(f.smCookie, f.projectId, "Sprint Unestimated", "Entregar auth",
                "2026-12-01", "2026-12-15");
        String unestimatedItemId = createItem(f.ownerCookie, f.projectId, "Sin puntos", "TODO", unestimatedSprintId, null);

        mockMvc.perform(post("/api/sprints/{id}/start", unestimatedSprintId).cookie(f.smCookie))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("SPRINT_INVALID_START"))
                .andExpect(jsonPath("$.message").value(containsString("SCR-2")));

        // Estimate item and start sprint -> 200 ACTIVE, frozen initialCommittedPoints, ceremonies created
        mockMvc.perform(patch("/api/items/{id}", unestimatedItemId)
                        .cookie(f.devCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("storyPoints", 5))))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/sprints/{id}/start", unestimatedSprintId).cookie(f.smCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.initialCommittedPoints").value(5))
                .andExpect(jsonPath("$.startedAt").isNotEmpty());

        // Adding a new item to ACTIVE sprint marks addedAfterSprintStart = true
        MvcResult midSprintRes = mockMvc.perform(post("/api/projects/{id}/items", f.projectId)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", "Added mid-sprint",
                                "status", "TODO",
                                "sprintId", unestimatedSprintId,
                                "storyPoints", 3
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.addedAfterSprintStart").value(true))
                .andReturn();
        String midSprintItemId = objectMapper.readTree(midSprintRes.getResponse().getContentAsString()).get("id").asText();

        // Ceremonies created in calendar (PLANNING, DAILY, REVIEW, RETRO)
        mockMvc.perform(get("/api/projects/{id}/calendar", f.projectId)
                        .cookie(f.smCookie)
                        .param("from", "2026-12-01T00:00:00Z")
                        .param("to", "2026-12-15T23:59:59Z"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[?(@.eventType=='PLANNING')]").isNotEmpty())
                .andExpect(jsonPath("$.items[?(@.eventType=='DAILY')]").isNotEmpty())
                .andExpect(jsonPath("$.items[?(@.eventType=='REVIEW')]").isNotEmpty())
                .andExpect(jsonPath("$.items[?(@.eventType=='RETRO')]").isNotEmpty());

        // DEV cannot edit storyPoints inside an ACTIVE sprint -> 403 FORBIDDEN_ROLE
        mockMvc.perform(patch("/api/items/{id}", midSprintItemId)
                        .cookie(f.devCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("storyPoints", 8))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN_ROLE"));

        // 4. Starting a second sprint while one is ACTIVE -> 409 ACTIVE_SPRINT_EXISTS
        String secondSprintId = createSprint(f.smCookie, f.projectId, "Sprint 2", "Siguiente meta",
                "2026-12-16", "2026-12-30");
        createItem(f.ownerCookie, f.projectId, "Next Sprint Task", "TODO", secondSprintId, 2);

        mockMvc.perform(post("/api/sprints/{id}/start", secondSprintId).cookie(f.smCookie))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ACTIVE_SPRINT_EXISTS"));
    }

    @Test
    void closeSprintRequiresCarryOverAndClosedSprintIsImmutable() throws Exception {
        Fixture f = setupScrumFixture();

        String sprint1 = createSprint(f.smCookie, f.projectId, "Sprint 1", "Meta 1", "2026-11-01", "2026-11-15");
        String sprint2 = createSprint(f.smCookie, f.projectId, "Sprint 2", "Meta 2", "2026-11-16", "2026-11-30");

        String doneItem = createItem(f.ownerCookie, f.projectId, "Terminada", "DONE", sprint1, 5);
        String openItem = createItem(f.ownerCookie, f.projectId, "Pendiente", "IN_PROGRESS", sprint1, 3);

        mockMvc.perform(post("/api/sprints/{id}/start", sprint1).cookie(f.smCookie))
                .andExpect(status().isOk());

        // Missing carry-over target -> 400 INVALID_CARRY_OVER
        mockMvc.perform(post("/api/sprints/{id}/close", sprint1)
                        .cookie(f.smCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_CARRY_OVER"));

        // SPRINT target without nextSprintId -> 400 INVALID_CARRY_OVER
        mockMvc.perform(post("/api/sprints/{id}/close", sprint1)
                        .cookie(f.smCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("carryOverTarget", "SPRINT"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_CARRY_OVER"));

        // Carry-over to next PLANNED sprint -> 200 CLOSED
        mockMvc.perform(post("/api/sprints/{id}/close", sprint1)
                        .cookie(f.smCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "carryOverTarget", "SPRINT",
                                "nextSprintId", sprint2
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"))
                .andExpect(jsonPath("$.closedAt").isNotEmpty());

        // Open item moved to sprint2 and normalized to TODO
        mockMvc.perform(get("/api/items/{id}", openItem).cookie(f.smCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sprintId").value(sprint2))
                .andExpect(jsonPath("$.status").value("TODO"));

        // Cannot restart or close again -> 409 SPRINT_CLOSED_IMMUTABLE
        mockMvc.perform(post("/api/sprints/{id}/start", sprint1).cookie(f.smCookie))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SPRINT_CLOSED_IMMUTABLE"));
        mockMvc.perform(post("/api/sprints/{id}/close", sprint1).cookie(f.smCookie))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SPRINT_CLOSED_IMMUTABLE"));

        // Cannot transition or delete items in a CLOSED sprint -> 409 SPRINT_CLOSED_IMMUTABLE
        mockMvc.perform(patch("/api/items/{id}/transition", doneItem)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("targetStatus", "IN_PROGRESS"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SPRINT_CLOSED_IMMUTABLE"));

        mockMvc.perform(delete("/api/items/{id}", doneItem).cookie(f.ownerCookie))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SPRINT_CLOSED_IMMUTABLE"));

        // Inverted scheduledEnd < scheduledStart rejected -> 400 VALIDATION_ERROR
        mockMvc.perform(post("/api/projects/{id}/items", f.projectId)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", "Rango invertido",
                                "scheduledStart", "2026-12-20T12:00:00Z",
                                "scheduledEnd", "2026-12-20T09:00:00Z"
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        // Carry-over to BACKLOG works too
        mockMvc.perform(post("/api/sprints/{id}/start", sprint2).cookie(f.smCookie))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/sprints/{id}/close", sprint2)
                        .cookie(f.smCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("carryOverTarget", "BACKLOG"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"));
        mockMvc.perform(get("/api/items/{id}", openItem).cookie(f.smCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sprintId").isEmpty())
                .andExpect(jsonPath("$.status").value("BACKLOG"));

        // Retro notes CRUD
        mockMvc.perform(post("/api/sprints/{id}/retro", sprint1)
                        .cookie(f.devCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "category", "WENT_WELL",
                                "content", "Buen ritmo de equipo"
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.category").value("WENT_WELL"));

        mockMvc.perform(get("/api/sprints/{id}/retro", sprint1).cookie(f.smCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].content").value("Buen ritmo de equipo"));
    }

    @Test
    void useBasicTemplateCreatesDraftSprintAndWeekdayDaily() throws Exception {
        UserSession owner = registerUser("Template Owner", "tpl-" + UUID.randomUUID() + "@example.com");
        String teamId = createTeam(owner.cookie, "Template Team");

        MvcResult projectRes = mockMvc.perform(post("/api/teams/{id}/projects", teamId)
                        .cookie(owner.cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Template Scrum",
                                "projectKey", "TPL",
                                "methodology", "SCRUM",
                                "useBasicTemplate", true
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.invitationCode").isNotEmpty())
                .andReturn();
        String projectId = objectMapper.readTree(projectRes.getResponse().getContentAsString()).get("id").asText();

        mockMvc.perform(get("/api/projects/{id}/sprints", projectId).cookie(owner.cookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].status").value("PLANNED"));

        LocalDate today = LocalDate.now();
        mockMvc.perform(get("/api/projects/{id}/calendar", projectId)
                        .cookie(owner.cookie)
                        .param("from", today.minusDays(1) + "T00:00:00Z")
                        .param("to", today.plusDays(14) + "T23:59:59Z"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[?(@.eventType=='DAILY')]").isNotEmpty())
                .andExpect(jsonPath("$.items[0].recurrenceRule").value("WEEKDAYS"));
    }

    private Fixture setupScrumFixture() throws Exception {
        UserSession owner = registerUser("Owner", "owner-" + UUID.randomUUID() + "@example.com");
        UserSession sm = registerUser("SM", "sm-" + UUID.randomUUID() + "@example.com");
        UserSession dev = registerUser("Dev", "dev-" + UUID.randomUUID() + "@example.com");
        String teamId = createTeam(owner.cookie, "Sprint Team");
        inviteAndAccept(owner.cookie, teamId, sm.cookie, "SM");
        inviteAndAccept(owner.cookie, teamId, dev.cookie, "DEV");

        MvcResult projectRes = mockMvc.perform(post("/api/teams/{id}/projects", teamId)
                        .cookie(owner.cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Scrum App",
                                "projectKey", "SCR",
                                "methodology", "SCRUM",
                                "useBasicTemplate", false
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        String projectId = objectMapper.readTree(projectRes.getResponse().getContentAsString()).get("id").asText();
        return new Fixture(owner.cookie, sm.cookie, dev.cookie, teamId, projectId);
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

    private String createItem(Cookie cookie, String projectId, String title, String status, String sprintId, Integer points) throws Exception {
        var payload = new java.util.LinkedHashMap<String, Object>();
        payload.put("title", title);
        payload.put("status", status);
        payload.put("sprintId", sprintId);
        if (points != null) {
            payload.put("storyPoints", points);
        }
        MvcResult res = mockMvc.perform(post("/api/projects/{id}/items", projectId)
                        .cookie(cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asText();
    }

    private record UserSession(Cookie cookie, String id) {
    }

    private record Fixture(Cookie ownerCookie, Cookie smCookie, Cookie devCookie, String teamId, String projectId) {
    }
}
