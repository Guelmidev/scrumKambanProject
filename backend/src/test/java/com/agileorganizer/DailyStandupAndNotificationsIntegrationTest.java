package com.agileorganizer;

import com.agileorganizer.notification.NotificationService;
import com.agileorganizer.notification.NotificationType;
import com.agileorganizer.project.Project;
import com.agileorganizer.project.ProjectRepository;
import com.agileorganizer.user.User;
import com.agileorganizer.user.UserRepository;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class DailyStandupAndNotificationsIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private NotificationService notificationService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ProjectRepository projectRepository;

    @Test
    void markAllAsReadUpdatesOnlyCallingUserUnreadNotifications() throws Exception {
        UserSession owner = registerUser("Owner Notif", "owner-n-" + UUID.randomUUID() + "@example.com");
        UserSession other = registerUser("Other Notif", "other-n-" + UUID.randomUUID() + "@example.com");

        String teamId = createTeam(owner.cookie, "Notif Team");
        String projectId = createProject(owner.cookie, teamId, "Notif Project", "NTF");
        Project project = projectRepository.findById(UUID.fromString(projectId)).orElseThrow();
        User ownerEntity = userRepository.findById(UUID.fromString(owner.id)).orElseThrow();
        User otherEntity = userRepository.findById(UUID.fromString(other.id)).orElseThrow();

        notificationService.notify(ownerEntity, project, NotificationType.ASSIGNED, "Unread 1", "/board");
        notificationService.notify(ownerEntity, project, NotificationType.REVIEW_REQUESTED, "Unread 2", "/board");
        notificationService.notify(otherEntity, project, NotificationType.ASSIGNED, "Other unread", "/board");

        mockMvc.perform(patch("/api/notifications/read-all").cookie(owner.cookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.updatedCount").value(2));

        // Second call is idempotent
        mockMvc.perform(patch("/api/notifications/read-all").cookie(owner.cookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.updatedCount").value(0));

        // Owner notifications are all read
        MvcResult ownerListRes = mockMvc.perform(get("/api/notifications").cookie(owner.cookie))
                .andExpect(status().isOk())
                .andReturn();
        for (JsonNode n : objectMapper.readTree(ownerListRes.getResponse().getContentAsString())) {
            assertThat(n.get("isRead").asBoolean()).isTrue();
        }

        // Other user's notification remains unread
        MvcResult otherListRes = mockMvc.perform(get("/api/notifications").cookie(other.cookie))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode otherList = objectMapper.readTree(otherListRes.getResponse().getContentAsString());
        assertThat(otherList).hasSize(1);
        assertThat(otherList.get(0).get("isRead").asBoolean()).isFalse();
    }

    @Test
    void dailyStandupGeneratesMeAndTeamScopesAndBlocksOutsiders() throws Exception {
        UserSession owner = registerUser("Owner Standup", "owner-s-" + UUID.randomUUID() + "@example.com");
        UserSession dev = registerUser("Dev Standup", "dev-s-" + UUID.randomUUID() + "@example.com");
        UserSession outsider = registerUser("Outsider", "out-s-" + UUID.randomUUID() + "@example.com");

        String teamId = createTeam(owner.cookie, "Standup Team");
        inviteAndAccept(owner.cookie, teamId, dev.cookie, "DEV");
        String projectId = createProject(owner.cookie, teamId, "Standup Project", "STD");

        // Owner task: IN_PROGRESS + blocked
        String ownerItem = createItem(owner.cookie, projectId, "Configurar CI en GitHub", "IN_PROGRESS", owner.id, true, "Esperando secreto");
        // Dev task: transitioned IN_PROGRESS -> IN_REVIEW (appears in yesterday)
        String devItem = createItem(owner.cookie, projectId, "Crear modal de Daily", "IN_PROGRESS", dev.id, false, null);
        mockMvc.perform(patch("/api/items/{id}/transition", devItem)
                        .cookie(dev.cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("targetStatus", "IN_REVIEW"))))
                .andExpect(status().isOk());

        // Outsider is rejected
        mockMvc.perform(get("/api/projects/{id}/daily-standup", projectId)
                        .param("scope", "me")
                        .cookie(outsider.cookie))
                .andExpect(status().isForbidden());

        // scope=me for owner includes owner's today & blocker, excludes dev's item
        MvcResult ownerRes = mockMvc.perform(get("/api/projects/{id}/daily-standup", projectId)
                        .param("scope", "me")
                        .cookie(owner.cookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.scope").value("me"))
                .andExpect(jsonPath("$.today.length()").value(1))
                .andExpect(jsonPath("$.today[0].id").value(ownerItem))
                .andExpect(jsonPath("$.blockers.length()").value(1))
                .andExpect(jsonPath("$.blockers[0].blockReason").value("Esperando secreto"))
                .andExpect(jsonPath("$.yesterday.length()").value(0))
                .andReturn();
        String ownerMd = objectMapper.readTree(ownerRes.getResponse().getContentAsString()).get("markdown").asText();
        assertThat(ownerMd).contains("Configurar CI en GitHub").contains("Esperando secreto");

        // scope=team includes dev's yesterday transition AND owner's today & blocker
        MvcResult teamRes = mockMvc.perform(get("/api/projects/{id}/daily-standup", projectId)
                        .param("scope", "team")
                        .cookie(owner.cookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.scope").value("team"))
                .andExpect(jsonPath("$.yesterday.length()").value(1))
                .andExpect(jsonPath("$.yesterday[0].id").value(devItem))
                .andExpect(jsonPath("$.today.length()").value(1))
                .andExpect(jsonPath("$.blockers.length()").value(1))
                .andReturn();
        String teamMd = objectMapper.readTree(teamRes.getResponse().getContentAsString()).get("markdown").asText();
        assertThat(teamMd).contains("Standup Project").contains("Crear modal de Daily").contains("Configurar CI en GitHub");
    }

    private UserSession registerUser(String name, String email) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", name,
                                "email", email,
                                "password", "password123"
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode json = objectMapper.readTree(res.getResponse().getContentAsString());
        return new UserSession(res.getResponse().getCookie("ao_session"), json.get("id").asText());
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

    private String createProject(Cookie cookie, String teamId, String name, String key) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/teams/{id}/projects", teamId)
                        .cookie(cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", name,
                                "projectKey", key,
                                "methodology", "SCRUM",
                                "useBasicTemplate", false
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asText();
    }

    private String createItem(Cookie cookie, String projectId, String title, String status,
                              String assigneeId, boolean isBlocked, String blockReason) throws Exception {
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
        String id = objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asText();
        if (isBlocked) {
            mockMvc.perform(patch("/api/items/{id}", id)
                            .cookie(cookie)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "isBlocked", true,
                                    "blockReason", blockReason != null ? blockReason : ""
                            ))))
                    .andExpect(status().isOk());
        }
        return id;
    }

    private record UserSession(Cookie cookie, String id) {
    }
}
