package com.agileorganizer;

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

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class CollaborationFeaturesIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void chatUnreadCountsMarkReadAndTypingIndicator() throws Exception {
        Fixture f = setupTwoMemberTeam();

        // Owner sends a team message and a DM to dev
        mockMvc.perform(post("/api/teams/{id}/chat/messages", f.teamId)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "channelType", "TEAM",
                                "content", "Hola equipo"
                        ))))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/teams/{id}/chat/messages", f.teamId)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "channelType", "PROJECT",
                                "projectId", f.projectId,
                                "content", "Actualización de proyecto"
                        ))))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/teams/{id}/chat/messages", f.teamId)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "channelType", "DM",
                                "recipientId", f.devUserId,
                                "content", "DM privado"
                        ))))
                .andExpect(status().isCreated());

        // Owner has 0 unread for own messages
        mockMvc.perform(get("/api/teams/{id}/chat/unread", f.teamId).cookie(f.ownerCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalUnread").value(0));

        // Dev sees 3 unread across TEAM, PROJECT, DM
        mockMvc.perform(get("/api/teams/{id}/chat/unread", f.teamId).cookie(f.devCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalUnread").value(3))
                .andExpect(jsonPath("$.byScope.TEAM").value(1))
                .andExpect(jsonPath("$.byScope['PROJECT:" + f.projectId + "']").value(1))
                .andExpect(jsonPath("$.byScope['DM:" + f.ownerUserId + "']").value(1));

        // Dev marks TEAM read -> total drops to 2
        mockMvc.perform(post("/api/teams/{id}/chat/read", f.teamId)
                        .cookie(f.devCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("channelType", "TEAM"))))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/teams/{id}/chat/unread", f.teamId).cookie(f.devCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalUnread").value(2));

        // Typing indicator succeeds for member and is forbidden for outsider
        mockMvc.perform(post("/api/teams/{id}/chat/typing", f.teamId)
                        .cookie(f.devCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("channelType", "TEAM"))))
                .andExpect(status().isNoContent());

        Cookie outsider = registerUser("Outsider", "out-" + UUID.randomUUID() + "@test.local").cookie;
        mockMvc.perform(post("/api/teams/{id}/chat/typing", f.teamId)
                        .cookie(outsider)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("channelType", "TEAM"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void taskDependenciesCycleDetectionAutoUnblockAndActivityTimeline() throws Exception {
        Fixture f = setupTwoMemberTeam();

        // Create two tasks: A (blocker) and B (dependent, assigned to dev)
        String taskA = createItem(f.ownerCookie, f.projectId, "API Backend", "IN_REVIEW", f.ownerUserId);
        String taskB = createItem(f.ownerCookie, f.projectId, "Pantalla UI", "TODO", f.devUserId);

        // Self-dependency rejected
        mockMvc.perform(post("/api/items/{id}/dependencies", taskB)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("dependsOnItemId", taskB))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        // B depends on A
        mockMvc.perform(post("/api/items/{id}/dependencies", taskB)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("dependsOnItemId", taskA))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.blockedBy", hasSize(1)))
                .andExpect(jsonPath("$.blockedBy[0].id").value(taskA))
                .andExpect(jsonPath("$.openBlockerCount").value(1));

        // 2-node cycle A depends on B rejected
        mockMvc.perform(post("/api/items/{id}/dependencies", taskA)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("dependsOnItemId", taskB))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("DEPENDENCY_CYCLE"));

        // List items returns openBlockerCount = 1 for taskB
        mockMvc.perform(get("/api/projects/{id}/items", f.projectId).cookie(f.ownerCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == '" + taskB + "')].openBlockerCount", contains(1)));

        // Owner completes taskA -> dev gets DEPENDENCY_UNBLOCKED notification
        mockMvc.perform(patch("/api/items/{id}/transition", taskA)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("targetStatus", "DONE"))))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/notifications").cookie(f.devCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.type == 'DEPENDENCY_UNBLOCKED')]").isNotEmpty());

        // Activity timeline endpoints return entries with actorName and itemKey for OWNER
        mockMvc.perform(get("/api/projects/{id}/activity", f.projectId)
                        .param("limit", "10")
                        .cookie(f.ownerCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", not(empty())))
                .andExpect(jsonPath("$[0].actorName").value("Owner Collab"))
                .andExpect(jsonPath("$[0].itemKey").isNotEmpty());

        // DEV is forbidden from viewing project-wide activity audit log
        mockMvc.perform(get("/api/projects/{id}/activity", f.projectId)
                        .param("limit", "10")
                        .cookie(f.devCookie))
                .andExpect(status().isForbidden());

        // Both OWNER and DEV can still inspect activity for a specific task
        mockMvc.perform(get("/api/items/{id}/activity", taskB).cookie(f.ownerCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.field == 'dependency')]").isNotEmpty());

        mockMvc.perform(get("/api/items/{id}/activity", taskB).cookie(f.devCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.field == 'dependency')]").isNotEmpty());

        // Remove dependency clears blockedBy
        mockMvc.perform(delete("/api/items/{id}/dependencies/{depId}", taskB, taskA)
                        .cookie(f.ownerCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.blockedBy", hasSize(0)))
                .andExpect(jsonPath("$.openBlockerCount").value(0));
    }

    private String createItem(Cookie cookie, String projectId, String title, String status, String assigneeId) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/projects/{id}/items", projectId)
                        .cookie(cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", title,
                                "status", status,
                                "assigneeId", assigneeId
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asText();
    }

    private UserFixture registerUser(String name, String email) throws Exception {
        MvcResult reg = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", name,
                                "email", email,
                                "password", "pass1234"
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        return new UserFixture(
                reg.getResponse().getCookie("ao_session"),
                objectMapper.readTree(reg.getResponse().getContentAsString()).get("id").asText()
        );
    }

    private Fixture setupTwoMemberTeam() throws Exception {
        UserFixture owner = registerUser("Owner Collab", "owner-" + UUID.randomUUID() + "@test.local");
        UserFixture dev = registerUser("Dev Collab", "dev-" + UUID.randomUUID() + "@test.local");

        MvcResult teamRes = mockMvc.perform(post("/api/teams")
                        .cookie(owner.cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("name", "Collab Team"))))
                .andExpect(status().isCreated())
                .andReturn();
        String teamId = objectMapper.readTree(teamRes.getResponse().getContentAsString()).get("id").asText();

        MvcResult invRes = mockMvc.perform(post("/api/teams/{id}/invitations", teamId)
                        .cookie(owner.cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("type", "CODE", "role", "DEV"))))
                .andExpect(status().isCreated())
                .andReturn();
        String code = objectMapper.readTree(invRes.getResponse().getContentAsString()).get("code").asText();

        mockMvc.perform(post("/api/invitations/accept")
                        .cookie(dev.cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("code", code))))
                .andExpect(status().isOk());

        MvcResult projRes = mockMvc.perform(post("/api/teams/{id}/projects", teamId)
                        .cookie(owner.cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Collab Project",
                                "projectKey", "CLB",
                                "methodology", "SCRUM",
                                "useBasicTemplate", false
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        String projectId = objectMapper.readTree(projRes.getResponse().getContentAsString()).get("id").asText();
        return new Fixture(owner.cookie, owner.userId, dev.cookie, dev.userId, teamId, projectId);
    }

    private record UserFixture(Cookie cookie, String userId) {}
    private record Fixture(Cookie ownerCookie, String ownerUserId, Cookie devCookie, String devUserId, String teamId, String projectId) {}
}
