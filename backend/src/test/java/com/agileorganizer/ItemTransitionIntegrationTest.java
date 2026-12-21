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

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class ItemTransitionIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void ca02_wipLimitExceededReturns409WithDetails() throws Exception {
        Fixture f = setupScrumProjectWithDev();

        // Create 3 items already IN_PROGRESS (default wipInProgressLimit = 3)
        for (int i = 1; i <= 3; i++) {
            createItem(f.ownerCookie, f.projectId, "WIP Task " + i, "IN_PROGRESS", f.devId, List.of("wip"));
        }
        String fourthItemId = createItem(f.ownerCookie, f.projectId, "Fourth Task", "TODO", f.devId, List.of("fourth"));

        mockMvc.perform(patch("/api/items/{id}/transition", fourthItemId)
                        .cookie(f.devCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("targetStatus", "IN_PROGRESS"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("WIP_LIMIT_EXCEEDED"))
                .andExpect(jsonPath("$.actionHint").isNotEmpty())
                .andExpect(jsonPath("$.details.column").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.details.current").value(3))
                .andExpect(jsonPath("$.details.limit").value(3));
    }

    @Test
    void ca03_invalidTransitionInScrumReturns400AndKeepsStatus() throws Exception {
        Fixture f = setupScrumProjectWithDev();

        String inProgressId = createItem(f.ownerCookie, f.projectId, "Doing Task", "IN_PROGRESS", f.devId, List.of());
        String todoId = createItem(f.ownerCookie, f.projectId, "Todo Task", "TODO", f.devId, List.of());

        mockMvc.perform(patch("/api/items/{id}/transition", inProgressId)
                        .cookie(f.devCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("targetStatus", "DONE"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_TRANSITION"));

        mockMvc.perform(patch("/api/items/{id}/transition", todoId)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("targetStatus", "DONE"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_TRANSITION"));

        // Verify status unchanged
        mockMvc.perform(get("/api/items/{id}", inProgressId).cookie(f.devCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"));
    }

    @Test
    void peerReviewApprovalModeAllowsPeerAndBlocksAssignee() throws Exception {
        Fixture f = setupScrumProjectWithDev();
        UserSession dev2 = registerUser("Dev Two", "dev2-" + UUID.randomUUID() + "@example.com");
        inviteAndAccept(f.ownerCookie, f.teamId, dev2.cookie, "DEV");

        mockMvc.perform(patch("/api/projects/{id}/settings", f.projectId)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("approvalMode", "PEER_REVIEW"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.approvalMode").value("PEER_REVIEW"));

        String itemId = createItem(f.ownerCookie, f.projectId, "Review Me", "IN_REVIEW", f.devId, List.of("review"));

        // Assignee cannot self-approve
        mockMvc.perform(patch("/api/items/{id}/transition", itemId)
                        .cookie(f.devCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("targetStatus", "DONE"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN_ROLE"));

        // Peer DEV can approve
        mockMvc.perform(patch("/api/items/{id}/transition", itemId)
                        .cookie(dev2.cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("targetStatus", "DONE"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DONE"))
                .andExpect(jsonPath("$.completedAt").isNotEmpty());
    }

    @Test
    void simpleMethodologyAllowsDirectFlowAndSkipsWip() throws Exception {
        UserSession owner = registerUser("Simple Owner", "simple-owner-" + UUID.randomUUID() + "@example.com");
        String teamId = createTeam(owner.cookie, "Simple Team");
        String projectId = createProject(owner.cookie, teamId, "Simple Project", "SMP", "SIMPLE");

        // Configure tight WIP limit that must be ignored in SIMPLE
        mockMvc.perform(patch("/api/projects/{id}/settings", projectId)
                        .cookie(owner.cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("wipInProgressLimit", 1))))
                .andExpect(status().isOk());

        String item1 = createItem(owner.cookie, projectId, "Simple 1", "IN_PROGRESS", owner.id, List.of());
        String item2 = createItem(owner.cookie, projectId, "Simple 2", "TODO", owner.id, List.of());

        // Move item2 into IN_PROGRESS even though item1 is already there
        mockMvc.perform(patch("/api/items/{id}/transition", item2)
                        .cookie(owner.cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("targetStatus", "IN_PROGRESS"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"));

        // Direct IN_PROGRESS -> DONE without IN_REVIEW
        mockMvc.perform(patch("/api/items/{id}/transition", item1)
                        .cookie(owner.cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("targetStatus", "DONE"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DONE"));
    }

    @Test
    void keywordsOptimisticLockSoftDeleteRestoreChecklistAndCommentsWork() throws Exception {
        Fixture f = setupScrumProjectWithDev();

        // Create item with keywords (verifies H2 compatibility)
        String itemId = createItem(f.ownerCookie, f.projectId, "Implementar login OAuth", "TODO", f.devId,
                List.of("oauth", "google", "login"));

        MvcResult getRes = mockMvc.perform(get("/api/items/{id}", itemId).cookie(f.ownerCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.itemKey").value("SCR-1"))
                .andExpect(jsonPath("$.keywords[0]").value("oauth"))
                .andExpect(jsonPath("$.keywords[1]").value("google"))
                .andExpect(jsonPath("$.keywords[2]").value("login"))
                .andReturn();
        int currentVersion = objectMapper.readTree(getRes.getResponse().getContentAsString()).get("version").asInt();

        // DEV can update storyPoints & block flags
        mockMvc.perform(patch("/api/items/{id}", itemId)
                        .cookie(f.devCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "storyPoints", 5,
                                "isBlocked", true,
                                "blockReason", "Waiting for credentials"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.storyPoints").value(5))
                .andExpect(jsonPath("$.isBlocked").value(true));

        // Stale version -> 409 CONCURRENT_MODIFICATION
        mockMvc.perform(patch("/api/items/{id}", itemId)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", "Conflicting Title",
                                "version", currentVersion - 1
                        ))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONCURRENT_MODIFICATION"));

        // DEV cannot edit title -> 403 FORBIDDEN_ROLE
        mockMvc.perform(patch("/api/items/{id}", itemId)
                        .cookie(f.devCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("title", "Illegal Edit"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN_ROLE"));

        // Checklist & comment
        MvcResult checkRes = mockMvc.perform(post("/api/items/{id}/checklist", itemId)
                        .cookie(f.devCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("text", "Add unit tests"))))
                .andExpect(status().isCreated())
                .andReturn();
        String checkId = objectMapper.readTree(checkRes.getResponse().getContentAsString()).get("id").asText();

        mockMvc.perform(patch("/api/checklist/{checkId}", checkId)
                        .cookie(f.devCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("isCompleted", true))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isCompleted").value(true));

        mockMvc.perform(post("/api/items/{id}/comments", itemId)
                        .cookie(f.devCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("content", "Primer avance listo"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.content").value("Primer avance listo"));

        // Soft delete hides from list, restore brings it back
        mockMvc.perform(delete("/api/items/{id}", itemId).cookie(f.ownerCookie))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/projects/{id}/items", f.projectId).cookie(f.ownerCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        mockMvc.perform(post("/api/items/{id}/restore", itemId).cookie(f.ownerCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(itemId))
                .andExpect(jsonPath("$.checklistCompleted").value(1))
                .andExpect(jsonPath("$.comments.length()").value(1));
    }

    private Fixture setupScrumProjectWithDev() throws Exception {
        UserSession owner = registerUser("Owner", "owner-" + UUID.randomUUID() + "@example.com");
        UserSession dev = registerUser("Dev One", "dev-" + UUID.randomUUID() + "@example.com");
        String teamId = createTeam(owner.cookie, "Scrum Team");
        inviteAndAccept(owner.cookie, teamId, dev.cookie, "DEV");
        String projectId = createProject(owner.cookie, teamId, "Scrum Project", "SCR", "SCRUM");
        return new Fixture(owner.cookie, dev.cookie, dev.id, teamId, projectId);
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
                                "methodology", methodology
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asText();
    }

    private String createItem(Cookie cookie, String projectId, String title, String status, String assigneeId, List<String> keywords) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/projects/{id}/items", projectId)
                        .cookie(cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", title,
                                "status", status,
                                "assigneeId", assigneeId,
                                "keywords", keywords
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asText();
    }

    private record UserSession(Cookie cookie, String id) {
    }

    private record Fixture(Cookie ownerCookie, Cookie devCookie, String devId, String teamId, String projectId) {
    }
}
