package com.agileorganizer;

import com.agileorganizer.audit.AuditLogRepository;
import com.agileorganizer.item.TaskCommentRepository;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class TeamMembershipIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private AuditLogRepository auditLogRepository;

    @Autowired
    private TaskCommentRepository taskCommentRepository;

    @Test
    void ca07_memberRemovalUnassignsActiveItemsAndPreservesAuditAndComments() throws Exception {
        UserSession owner = registerUser("Owner", "ca07-owner-" + UUID.randomUUID() + "@example.com");
        UserSession dev = registerUser("Dev", "ca07-dev-" + UUID.randomUUID() + "@example.com");

        String teamId = createTeam(owner.cookie, "CA07 Team");
        String code = createCodeInvitation(owner.cookie, teamId, "DEV");
        acceptCodeInvitation(dev.cookie, code);

        String projectId = createProject(owner.cookie, teamId, "CA07 Project", "CA7");

        String item1 = createItem(owner.cookie, projectId, "Task 1", "IN_PROGRESS", dev.id);
        String item2 = createItem(owner.cookie, projectId, "Task 2", "IN_PROGRESS", dev.id);
        String doneItem = createItem(owner.cookie, projectId, "Task Done", "DONE", dev.id);

        // Add comment authored by DEV on item1
        mockMvc.perform(post("/api/items/{id}/comments", item1)
                        .cookie(dev.cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("content", "Leaving a trace"))))
                .andExpect(status().isCreated());

        long auditCountBefore = auditLogRepository.findByItemIdOrderByCreatedAtAsc(UUID.fromString(item1)).size();
        assertFalse(auditCountBefore == 0);

        // Expel DEV from team
        mockMvc.perform(delete("/api/teams/{teamId}/members/{userId}", teamId, dev.id)
                        .cookie(owner.cookie))
                .andExpect(status().isNoContent());

        // Non-DONE items are unassigned
        mockMvc.perform(get("/api/items/{id}", item1).cookie(owner.cookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assigneeId").isEmpty());
        mockMvc.perform(get("/api/items/{id}", item2).cookie(owner.cookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assigneeId").isEmpty());

        // DONE item retains historical assignee
        mockMvc.perform(get("/api/items/{id}", doneItem).cookie(owner.cookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assigneeId").value(dev.id));

        // Audit logs & comments remain intact
        assertEquals(auditCountBefore, auditLogRepository.findByItemIdOrderByCreatedAtAsc(UUID.fromString(item1)).size());
        assertEquals(1, taskCommentRepository.findByItemIdWithAuthorOrderByCreatedAtAsc(UUID.fromString(item1)).size());
    }

    @Test
    void ca07_ownerCannotLeaveWithOtherMembersUntilOwnershipTransferred() throws Exception {
        UserSession owner = registerUser("Owner", "own-t-" + UUID.randomUUID() + "@example.com");
        UserSession sm = registerUser("SM", "sm-t-" + UUID.randomUUID() + "@example.com");

        String teamId = createTeam(owner.cookie, "Transfer Team");
        String code = createCodeInvitation(owner.cookie, teamId, "SM");
        acceptCodeInvitation(sm.cookie, code);

        // OWNER cannot leave while another member exists
        mockMvc.perform(delete("/api/teams/{teamId}/members/{userId}", teamId, owner.id)
                        .cookie(owner.cookie))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("OWNER_TRANSFER_REQUIRED"));

        // SM cannot transfer OWNER role
        mockMvc.perform(patch("/api/teams/{teamId}/members/{userId}/role", teamId, sm.id)
                        .cookie(sm.cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("role", "OWNER"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN_ROLE"));

        // OWNER transfers OWNER role to SM
        mockMvc.perform(patch("/api/teams/{teamId}/members/{userId}/role", teamId, sm.id)
                        .cookie(owner.cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("role", "OWNER"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("OWNER"));

        // Former OWNER (now SM) can leave
        mockMvc.perform(delete("/api/teams/{teamId}/members/{userId}", teamId, owner.id)
                        .cookie(owner.cookie))
                .andExpect(status().isNoContent());
    }

    @Test
    void revokedInvitationReturns422InvalidInvitation() throws Exception {
        UserSession owner = registerUser("Owner", "inv-owner-" + UUID.randomUUID() + "@example.com");
        UserSession dev = registerUser("Dev", "inv-dev-" + UUID.randomUUID() + "@example.com");
        String teamId = createTeam(owner.cookie, "Invite Team");

        MvcResult invRes = mockMvc.perform(post("/api/teams/{id}/invitations", teamId)
                        .cookie(owner.cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("type", "CODE", "role", "DEV"))))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode inv = objectMapper.readTree(invRes.getResponse().getContentAsString());
        String invId = inv.get("id").asText();
        String code = inv.get("code").asText();

        mockMvc.perform(delete("/api/teams/{id}/invitations/{invId}", teamId, invId)
                        .cookie(owner.cookie))
                .andExpect(status().isNoContent());

        mockMvc.perform(post("/api/invitations/accept")
                        .cookie(dev.cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("code", code))))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("INVITATION_INVALID"));
    }

    @Test
    void existingMemberDoesNotConsumeSingleUseInvitation() throws Exception {
        UserSession owner = registerUser("Owner", "reuse-owner-" + UUID.randomUUID() + "@example.com");
        UserSession dev = registerUser("Dev", "reuse-dev-" + UUID.randomUUID() + "@example.com");
        String teamId = createTeam(owner.cookie, "Single Use Team");

        MvcResult invRes = mockMvc.perform(post("/api/teams/{id}/invitations", teamId)
                        .cookie(owner.cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "type", "CODE",
                                "role", "DEV",
                                "maxUses", 1
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        String code = objectMapper.readTree(invRes.getResponse().getContentAsString()).get("code").asText();

        // Owner (already member) accepts -> does not consume the single use
        mockMvc.perform(post("/api/invitations/accept")
                        .cookie(owner.cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("code", code))))
                .andExpect(status().isOk());

        // New dev can still redeem the maxUses = 1 invitation
        mockMvc.perform(post("/api/invitations/accept")
                        .cookie(dev.cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("code", code))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("DEV"));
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

    private String createCodeInvitation(Cookie ownerCookie, String teamId, String role) throws Exception {
        MvcResult invRes = mockMvc.perform(post("/api/teams/{id}/invitations", teamId)
                        .cookie(ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("type", "CODE", "role", role))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(invRes.getResponse().getContentAsString()).get("code").asText();
    }

    private void acceptCodeInvitation(Cookie cookie, String code) throws Exception {
        mockMvc.perform(post("/api/invitations/accept")
                        .cookie(cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("code", code))))
                .andExpect(status().isOk());
    }

    private String createProject(Cookie cookie, String teamId, String name, String key) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/teams/{id}/projects", teamId)
                        .cookie(cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", name,
                                "projectKey", key,
                                "methodology", "SCRUM"
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asText();
    }

    private String createItem(Cookie cookie, String projectId, String title, String status, String assigneeId) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/projects/{id}/items", projectId)
                        .cookie(cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", title,
                                "status", status,
                                "assigneeId", assigneeId
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asText();
    }

    private record UserSession(Cookie cookie, String id) {
    }
}
