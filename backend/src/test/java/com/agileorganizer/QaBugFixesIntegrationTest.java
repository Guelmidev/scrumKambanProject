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

import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class QaBugFixesIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void checklistDeleteWorksAndRejectsClosedSprint() throws Exception {
        Fixture f = setupScrumFixture();
        String sprintId = createSprint(f.ownerCookie, f.projectId, "Sprint Check", "Meta", "2026-12-01", "2026-12-15");
        String itemId = createItem(f.ownerCookie, f.projectId, "Task with checks", "TODO", sprintId, 3);

        MvcResult addRes = mockMvc.perform(post("/api/items/{id}/checklist", itemId)
                        .cookie(f.devCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("text", "Subtarea 1"))))
                .andExpect(status().isCreated())
                .andReturn();
        String checkId = objectMapper.readTree(addRes.getResponse().getContentAsString()).get("id").asText();

        mockMvc.perform(get("/api/items/{id}", itemId).cookie(f.ownerCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.checklistTotal").value(1));

        // Delete checklist item -> 204 and count drops to 0
        mockMvc.perform(delete("/api/checklist/{checkId}", checkId).cookie(f.devCookie))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/items/{id}", itemId).cookie(f.ownerCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.checklistTotal").value(0));

        // Add another checklist item, start sprint, move item to DONE, close sprint -> immutable (409)
        MvcResult addRes2 = mockMvc.perform(post("/api/items/{id}/checklist", itemId)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("text", "Subtarea cerrada"))))
                .andExpect(status().isCreated())
                .andReturn();
        String checkId2 = objectMapper.readTree(addRes2.getResponse().getContentAsString()).get("id").asText();

        mockMvc.perform(post("/api/sprints/{id}/start", sprintId).cookie(f.ownerCookie))
                .andExpect(status().isOk());
        mockMvc.perform(patch("/api/items/{id}/transition", itemId)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("targetStatus", "IN_PROGRESS"))))
                .andExpect(status().isOk());
        mockMvc.perform(patch("/api/items/{id}/transition", itemId)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("targetStatus", "IN_REVIEW"))))
                .andExpect(status().isOk());
        mockMvc.perform(patch("/api/items/{id}/transition", itemId)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("targetStatus", "DONE"))))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/sprints/{id}/close", sprintId)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk());

        mockMvc.perform(delete("/api/checklist/{checkId}", checkId2).cookie(f.ownerCookie))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SPRINT_CLOSED_IMMUTABLE"));
    }

    @Test
    void clearStoryPointsSetsNullAndTodoToBacklogRulesEnforced() throws Exception {
        Fixture f = setupScrumFixture();
        String itemId = createItem(f.ownerCookie, f.projectId, "Estimated Task", "TODO", null, 5);

        // Clear storyPoints -> null
        mockMvc.perform(patch("/api/items/{id}", itemId)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("clearStoryPoints", true))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.storyPoints").value(nullValue()));

        // DEV cannot move TODO -> BACKLOG -> 403
        mockMvc.perform(patch("/api/items/{id}/transition", itemId)
                        .cookie(f.devCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("targetStatus", "BACKLOG"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN_ROLE"));

        // OWNER can move TODO -> BACKLOG -> 200
        mockMvc.perform(patch("/api/items/{id}/transition", itemId)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("targetStatus", "BACKLOG"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("BACKLOG"));

        // Move back to TODO, assign to ACTIVE sprint -> TODO -> BACKLOG rejected with 409
        mockMvc.perform(patch("/api/items/{id}", itemId)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("storyPoints", 3))))
                .andExpect(status().isOk());
        mockMvc.perform(patch("/api/items/{id}/transition", itemId)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("targetStatus", "TODO"))))
                .andExpect(status().isOk());

        String sprintId = createSprint(f.ownerCookie, f.projectId, "Sprint Activo", "Entregar QA", "2026-12-01", "2026-12-15");
        mockMvc.perform(patch("/api/items/{id}", itemId)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("sprintId", sprintId))))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/sprints/{id}/start", sprintId).cookie(f.ownerCookie))
                .andExpect(status().isOk());

        mockMvc.perform(patch("/api/items/{id}/transition", itemId)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("targetStatus", "BACKLOG"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CANNOT_UNASSIGN_ACTIVE_SPRINT"));

        // DEV cannot clearStoryPoints inside ACTIVE sprint -> 403
        mockMvc.perform(patch("/api/items/{id}", itemId)
                        .cookie(f.devCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("clearStoryPoints", true))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN_ROLE"));
    }

    @Test
    void plannedSprintCanBeUpdatedAndDeletedButActiveOrClosedCannot() throws Exception {
        Fixture f = setupScrumFixture();
        String sprintId = createSprint(f.ownerCookie, f.projectId, "Sprint Sin Meta", "", "2026-12-01", "2026-12-15");
        String itemId = createItem(f.ownerCookie, f.projectId, "Planned Task", "TODO", sprintId, 3);

        // Update goal & dates on PLANNED sprint
        mockMvc.perform(patch("/api/sprints/{id}", sprintId)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Sprint Editado",
                                "goal", "Meta definida",
                                "endDate", "2026-12-20"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Sprint Editado"))
                .andExpect(jsonPath("$.goal").value("Meta definida"))
                .andExpect(jsonPath("$.endDate").value("2026-12-20"));

        // Delete PLANNED sprint -> 204 and task returns to BACKLOG with sprintId null
        mockMvc.perform(delete("/api/sprints/{id}", sprintId).cookie(f.ownerCookie))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/items/{id}", itemId).cookie(f.ownerCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("BACKLOG"))
                .andExpect(jsonPath("$.sprintId").value(nullValue()));

        // Create, start, try deleting ACTIVE (409), close, try updating/deleting CLOSED (409)
        String activeId = createSprint(f.ownerCookie, f.projectId, "Sprint Activo", "Meta", "2026-12-01", "2026-12-15");
        createItem(f.ownerCookie, f.projectId, "Active Task", "TODO", activeId, 2);
        mockMvc.perform(post("/api/sprints/{id}/start", activeId).cookie(f.ownerCookie))
                .andExpect(status().isOk());

        mockMvc.perform(delete("/api/sprints/{id}", activeId).cookie(f.ownerCookie))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_TRANSITION"));

        mockMvc.perform(post("/api/sprints/{id}/close", activeId)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("carryOverTarget", "BACKLOG"))))
                .andExpect(status().isOk());

        mockMvc.perform(patch("/api/sprints/{id}", activeId)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("goal", "Intento cambio"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SPRINT_CLOSED_IMMUTABLE"));

        mockMvc.perform(delete("/api/sprints/{id}", activeId).cookie(f.ownerCookie))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_TRANSITION"));
    }

    @Test
    void activeSprintRejectsBlankGoalAndDateChangeAndItemRejectsConflictingPoints() throws Exception {
        Fixture f = setupScrumFixture();
        String sprintId = createSprint(f.ownerCookie, f.projectId, "Sprint Active Guards", "Meta real", "2026-12-01", "2026-12-15");
        String itemId = createItem(f.ownerCookie, f.projectId, "Guard Task", "TODO", sprintId, 3);

        // Conflicting clearStoryPoints + storyPoints -> 400
        mockMvc.perform(patch("/api/items/{id}", itemId)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("clearStoryPoints", true, "storyPoints", 5))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        mockMvc.perform(post("/api/sprints/{id}/start", sprintId).cookie(f.ownerCookie))
                .andExpect(status().isOk());

        // Blank goal on ACTIVE sprint -> 400
        mockMvc.perform(patch("/api/sprints/{id}", sprintId)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("goal", "   "))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        // Date change on ACTIVE sprint -> 409
        mockMvc.perform(patch("/api/sprints/{id}", sprintId)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("endDate", "2026-12-22"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SPRINT_ACTIVE_DATES_IMMUTABLE"));
    }

    @Test
    void calendarGuardsDevFromCeremoniesAndRejectsInvalidRecurrenceUntil() throws Exception {
        Fixture f = setupScrumFixture();
        String sprintId = createSprint(f.ownerCookie, f.projectId, "Sprint Cal Guard", "Meta", "2026-12-01", "2026-12-15");
        createItem(f.ownerCookie, f.projectId, "Cal Item", "TODO", sprintId, 2);
        mockMvc.perform(post("/api/sprints/{id}/start", sprintId).cookie(f.ownerCookie))
                .andExpect(status().isOk());

        // recurrenceUntil before startAt -> 400
        mockMvc.perform(post("/api/projects/{id}/events", f.projectId)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", "Evento Malo",
                                "type", "CUSTOM",
                                "startAt", "2026-12-10T10:00:00Z",
                                "endAt", "2026-12-10T11:00:00Z",
                                "recurrenceRule", "DAILY",
                                "recurrenceUntil", "2026-12-01"
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        // Find PLANNING ceremony id and ensure DEV cannot delete it (403)
        MvcResult calRes = mockMvc.perform(get("/api/projects/{id}/calendar", f.projectId)
                        .cookie(f.devCookie)
                        .param("from", "2026-12-01T00:00:00Z")
                        .param("to", "2026-12-15T23:59:59Z"))
                .andExpect(status().isOk())
                .andReturn();
        String planningEventId = null;
        for (JsonNode node : objectMapper.readTree(calRes.getResponse().getContentAsString()).get("items")) {
            if ("EVENT".equals(node.get("kind").asText()) && "PLANNING".equals(node.get("eventType").asText())) {
                planningEventId = node.get("sourceId").asText();
                break;
            }
        }
        org.junit.jupiter.api.Assertions.assertNotNull(planningEventId);
        mockMvc.perform(delete("/api/events/{id}", planningEventId).cookie(f.devCookie))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN_ROLE"));
    }

    @Test
    void softDeletedItemBlocksChildMutationsAndBrandingFileEnforcesTenantAuth() throws Exception {
        Fixture f = setupScrumFixture();
        String itemId = createItem(f.ownerCookie, f.projectId, "Task to delete", "TODO", null, 2);

        MvcResult checkRes = mockMvc.perform(post("/api/items/{id}/checklist", itemId)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("text", "Sub"))))
                .andExpect(status().isCreated())
                .andReturn();
        String checkId = objectMapper.readTree(checkRes.getResponse().getContentAsString()).get("id").asText();

        MvcResult commentRes = mockMvc.perform(post("/api/items/{id}/comments", itemId)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("content", "Hola"))))
                .andExpect(status().isCreated())
                .andReturn();
        String commentId = objectMapper.readTree(commentRes.getResponse().getContentAsString()).get("id").asText();

        mockMvc.perform(delete("/api/items/{id}", itemId).cookie(f.ownerCookie))
                .andExpect(status().isNoContent());

        mockMvc.perform(delete("/api/checklist/{id}", checkId).cookie(f.ownerCookie))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/comments/{id}", commentId).cookie(f.ownerCookie))
                .andExpect(status().isNotFound());

        // Cross-tenant branding access blocked (403)
        byte[] png = new byte[]{
                (byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A,
                0x00, 0x00, 0x00, 0x0D, 'I', 'H', 'D', 'R',
                0x00, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x01,
                0x08, 0x06, 0x00, 0x00, 0x00, 0x1F, 0x15, (byte) 0xC4, (byte) 0x89
        };
        MvcResult avatarRes = mockMvc.perform(multipart("/api/users/me/avatar")
                        .file(new org.springframework.mock.web.MockMultipartFile("file", "a.png", "image/png", png))
                        .cookie(f.ownerCookie))
                .andExpect(status().isOk())
                .andReturn();
        String avatarUrl = objectMapper.readTree(avatarRes.getResponse().getContentAsString()).get("avatarUrl").asText();

        Cookie outsiderCookie = registerAndGetCookie("Outsider", "outsider." + UUID.randomUUID().toString().substring(0, 8) + "@test.local");
        mockMvc.perform(get(avatarUrl).cookie(outsiderCookie))
                .andExpect(status().isForbidden());
    }

    @Test
    void iteration3GuardsDownloadDeletedAttachmentRestoreWipAndRecurrenceClear() throws Exception {
        Fixture f = setupScrumFixture();

        // 1. Download attachment on soft-deleted item -> 404
        String itemWithFile = createItem(f.ownerCookie, f.projectId, "File Task", "TODO", null, 2);
        byte[] png = new byte[]{
                (byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A,
                0x00, 0x00, 0x00, 0x0D, 'I', 'H', 'D', 'R',
                0x00, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x01,
                0x08, 0x06, 0x00, 0x00, 0x00, 0x1F, 0x15, (byte) 0xC4, (byte) 0x89
        };
        MvcResult upRes = mockMvc.perform(multipart("/api/items/{id}/attachments", itemWithFile)
                        .file(new org.springframework.mock.web.MockMultipartFile("file", "f.png", "image/png", png))
                        .cookie(f.ownerCookie))
                .andExpect(status().isCreated())
                .andReturn();
        String attId = objectMapper.readTree(upRes.getResponse().getContentAsString()).get("id").asText();
        mockMvc.perform(delete("/api/items/{id}", itemWithFile).cookie(f.ownerCookie))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/attachments/{id}/download", attId).cookie(f.ownerCookie))
                .andExpect(status().isNotFound());

        // 2. Restore item blocked when WIP limit is full -> 409 WIP_LIMIT_EXCEEDED
        mockMvc.perform(patch("/api/projects/{id}/settings", f.projectId)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("wipInProgressLimit", 1))))
                .andExpect(status().isOk());
        String ip1 = createItem(f.ownerCookie, f.projectId, "IP 1", "IN_PROGRESS", null, 2);
        mockMvc.perform(delete("/api/items/{id}", ip1).cookie(f.ownerCookie))
                .andExpect(status().isNoContent());
        createItem(f.ownerCookie, f.projectId, "IP 2", "IN_PROGRESS", null, 2);
        mockMvc.perform(post("/api/items/{id}/restore", ip1).cookie(f.ownerCookie))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("WIP_LIMIT_EXCEEDED"));

        // 3. Updating recurrenceRule to NONE clears recurrenceUntil
        MvcResult evRes = mockMvc.perform(post("/api/projects/{id}/events", f.projectId)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", "Weekly Ev",
                                "type", "CUSTOM",
                                "startAt", "2026-12-01T10:00:00Z",
                                "endAt", "2026-12-01T11:00:00Z",
                                "recurrenceRule", "WEEKLY",
                                "recurrenceUntil", "2026-12-31"
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        String evId = objectMapper.readTree(evRes.getResponse().getContentAsString()).get("id").asText();
        mockMvc.perform(patch("/api/events/{id}", evId)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("recurrenceRule", "NONE"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.recurrenceUntil").value(nullValue()));
    }

    private Fixture setupScrumFixture() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        Cookie ownerCookie = registerAndGetCookie("QA Owner", "qa.owner." + suffix + "@test.local");
        Cookie devCookie = registerAndGetCookie("QA Dev", "qa.dev." + suffix + "@test.local");

        MvcResult teamRes = mockMvc.perform(post("/api/teams")
                        .cookie(ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("name", "QA Fixes Team " + suffix))))
                .andExpect(status().isCreated())
                .andReturn();
        String teamId = objectMapper.readTree(teamRes.getResponse().getContentAsString()).get("id").asText();

        MvcResult invRes = mockMvc.perform(post("/api/teams/{id}/invitations", teamId)
                        .cookie(ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("type", "CODE", "role", "DEV"))))
                .andExpect(status().isCreated())
                .andReturn();
        String code = objectMapper.readTree(invRes.getResponse().getContentAsString()).get("code").asText();

        mockMvc.perform(post("/api/invitations/accept")
                        .cookie(devCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("code", code))))
                .andExpect(status().isOk());

        MvcResult projRes = mockMvc.perform(post("/api/teams/{id}/projects", teamId)
                        .cookie(ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "QA Scrum " + suffix,
                                "projectKey", "QAF",
                                "methodology", "SCRUM",
                                "useBasicTemplate", false
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        String projectId = objectMapper.readTree(projRes.getResponse().getContentAsString()).get("id").asText();

        return new Fixture(ownerCookie, devCookie, projectId);
    }

    private Cookie registerAndGetCookie(String name, String email) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", name,
                                "email", email,
                                "password", "password123"
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        return res.getResponse().getCookie("ao_session");
    }

    private String createSprint(Cookie cookie, String projectId, String name, String goal,
                                String startDate, String endDate) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/projects/{id}/sprints", projectId)
                        .cookie(cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", name,
                                "goal", goal,
                                "startDate", startDate,
                                "endDate", endDate
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asText();
    }

    private String createItem(Cookie cookie, String projectId, String title, String status,
                              String sprintId, Integer storyPoints) throws Exception {
        Map<String, Object> body = new java.util.HashMap<>();
        body.put("title", title);
        body.put("status", status);
        if (sprintId != null) body.put("sprintId", sprintId);
        if (storyPoints != null) body.put("storyPoints", storyPoints);

        MvcResult res = mockMvc.perform(post("/api/projects/{id}/items", projectId)
                        .cookie(cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode json = objectMapper.readTree(res.getResponse().getContentAsString());
        return json.get("id").asText();
    }

    private record Fixture(Cookie ownerCookie, Cookie devCookie, String projectId) {
    }
}
