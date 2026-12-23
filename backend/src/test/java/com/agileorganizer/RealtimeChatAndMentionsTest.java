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

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class RealtimeChatAndMentionsTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void commentEditDeleteMentionAndGlobalSearch() throws Exception {
        Fixture f = setupTwoMemberTeam();

        // Create item with specific description
        MvcResult itemRes = mockMvc.perform(post("/api/projects/{id}/items", f.projectId)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", "Configurar notificaciones",
                                "description", "Integrar token secretodesc en backend",
                                "status", "TODO"
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        String itemId = objectMapper.readTree(itemRes.getResponse().getContentAsString()).get("id").asText();

        // Add comment mentioning dev by name
        MvcResult commentRes = mockMvc.perform(post("/api/items/{id}/comments", itemId)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "content", "Hola @lucia revisa palabraencomentario porfa"
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        String commentId = objectMapper.readTree(commentRes.getResponse().getContentAsString()).get("id").asText();

        // Verify dev received MENTIONED notification
        mockMvc.perform(get("/api/notifications").cookie(f.devCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.type == 'MENTIONED')]").isNotEmpty());

        // Global search finds item by description
        mockMvc.perform(get("/api/projects/{id}/items", f.projectId)
                        .param("q", "secretodesc")
                        .cookie(f.ownerCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(itemId));

        // Global search finds item by comment content
        mockMvc.perform(get("/api/projects/{id}/items", f.projectId)
                        .param("q", "palabraencomentario")
                        .cookie(f.ownerCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(itemId));

        // Edit comment (author succeeds, dev forbidden)
        mockMvc.perform(patch("/api/comments/{id}", commentId)
                        .cookie(f.devCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("content", "Intento ajeno"))))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/comments/{id}", commentId)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("content", "Comentario editado"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").value("Comentario editado"))
                .andExpect(jsonPath("$.updatedAt").isNotEmpty());

        // Delete comment
        mockMvc.perform(delete("/api/comments/{id}", commentId).cookie(f.ownerCookie))
                .andExpect(status().isNoContent());
    }

    @Test
    void teamChatAndDirectMessagesAndChatWebhookSetting() throws Exception {
        Fixture f = setupTwoMemberTeam();

        // Team channel message
        MvcResult teamMsgRes = mockMvc.perform(post("/api/teams/{id}/chat/messages", f.teamId)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "channelType", "TEAM",
                                "content", "Bienvenidos al canal @lucia"
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.channelType").value("TEAM"))
                .andReturn();
        String msgId = objectMapper.readTree(teamMsgRes.getResponse().getContentAsString()).get("id").asText();

        mockMvc.perform(get("/api/teams/{id}/chat/messages", f.teamId)
                        .param("channel", "TEAM")
                        .cookie(f.devCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].content").value("Bienvenidos al canal @lucia"));

        // Direct message from owner to dev
        mockMvc.perform(post("/api/teams/{id}/chat/messages", f.teamId)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "channelType", "DM",
                                "recipientId", f.devUserId,
                                "content", "Mensaje privado de prueba"
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.channelType").value("DM"));

        mockMvc.perform(get("/api/teams/{id}/chat/messages", f.teamId)
                        .param("channel", "DM")
                        .param("peerId", f.ownerUserId)
                        .cookie(f.devCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].content").value("Mensaje privado de prueba"));

        // Dev received DIRECT_MESSAGE notification
        mockMvc.perform(get("/api/notifications").cookie(f.devCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.type == 'DIRECT_MESSAGE')]").isNotEmpty());

        // Delete team chat message
        mockMvc.perform(delete("/api/chat/messages/{id}", msgId).cookie(f.ownerCookie))
                .andExpect(status().isNoContent());

        // Save chatWebhookUrl in project settings
        mockMvc.perform(patch("/api/projects/{id}/settings", f.projectId)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "chatWebhookUrl", "https://hooks.slack.com/services/TEST/TEST/TEST"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.chatWebhookUrl").value("https://hooks.slack.com/services/TEST/TEST/TEST"));
    }

    @Test
    void localAndLanOriginsCanPostChatAndMarkReadClearsUnreadCount() throws Exception {
        Fixture f = setupTwoMemberTeam();

        // Send from 127.0.0.1 origin (previously rejected with 403 Invalid CORS request)
        mockMvc.perform(post("/api/teams/{id}/chat/messages", f.teamId)
                        .cookie(f.ownerCookie)
                        .header("Origin", "http://127.0.0.1:5173")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "channelType", "TEAM",
                                "content", "Mensaje desde 127.0.0.1"
                        ))))
                .andExpect(status().isCreated());

        // Send from LAN IP origin
        mockMvc.perform(post("/api/teams/{id}/chat/messages", f.teamId)
                        .cookie(f.ownerCookie)
                        .header("Origin", "http://192.168.1.25:5173")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "channelType", "TEAM",
                                "content", "Mensaje desde LAN"
                        ))))
                .andExpect(status().isCreated());

        // Dev sees 2 unread messages in TEAM
        mockMvc.perform(get("/api/teams/{id}/chat/unread", f.teamId).cookie(f.devCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalUnread").value(2))
                .andExpect(jsonPath("$.byScope.TEAM").value(2));

        // Dev marks TEAM read from LAN origin -> unread becomes 0
        mockMvc.perform(post("/api/teams/{id}/chat/read", f.teamId)
                        .cookie(f.devCookie)
                        .header("Origin", "http://192.168.1.25:5173")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("channelType", "TEAM"))))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/teams/{id}/chat/unread", f.teamId).cookie(f.devCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalUnread").value(0));
    }

    @Test
    void projectChatCustomChannelsPrivateVisibilityAndDeleteProject() throws Exception {
        Fixture f = setupTwoMemberTeam();

        // Project chat message
        mockMvc.perform(post("/api/teams/{id}/chat/messages", f.teamId)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "channelType", "PROJECT",
                                "projectId", f.projectId,
                                "content", "Mensaje del proyecto"
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.channelType").value("PROJECT"))
                .andExpect(jsonPath("$.projectId").value(f.projectId));

        mockMvc.perform(get("/api/teams/{id}/chat/messages", f.teamId)
                        .param("channel", "PROJECT")
                        .param("projectId", f.projectId)
                        .cookie(f.devCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].content").value("Mensaje del proyecto"));

        // DEV cannot create custom channels
        mockMvc.perform(post("/api/teams/{id}/chat/channels", f.teamId)
                        .cookie(f.devCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "dev-only",
                                "isPrivate", false
                        ))))
                .andExpect(status().isForbidden());

        // OWNER creates private channel without dev
        MvcResult privRes = mockMvc.perform(post("/api/teams/{id}/chat/channels", f.teamId)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Dirección Privada",
                                "description", "Solo leads",
                                "isPrivate", true
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("direccion-privada"))
                .andExpect(jsonPath("$.isPrivate").value(true))
                .andReturn();
        String privateChannelId = objectMapper.readTree(privRes.getResponse().getContentAsString()).get("id").asText();

        // DEV does not see private channel and gets 403 reading it
        mockMvc.perform(get("/api/teams/{id}/chat/channels", f.teamId).cookie(f.devCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));

        mockMvc.perform(get("/api/teams/{id}/chat/messages", f.teamId)
                        .param("channel", "CHANNEL")
                        .param("channelId", privateChannelId)
                        .cookie(f.devCookie))
                .andExpect(status().isForbidden());

        // OWNER posts and deletes private channel
        mockMvc.perform(post("/api/teams/{id}/chat/messages", f.teamId)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "channelType", "CHANNEL",
                                "channelId", privateChannelId,
                                "content", "Tema confidencial"
                        ))))
                .andExpect(status().isCreated());

        mockMvc.perform(delete("/api/chat/channels/{id}", privateChannelId).cookie(f.ownerCookie))
                .andExpect(status().isNoContent());

        // Delete project: DEV forbidden, OWNER succeeds
        mockMvc.perform(delete("/api/projects/{id}", f.projectId).cookie(f.devCookie))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/api/projects/{id}", f.projectId).cookie(f.ownerCookie))
                .andExpect(status().isNoContent());
    }

    @Test
    void realtimeStreamRejectsForeignTeamIdWithOwnProjectId() throws Exception {
        Fixture f = setupTwoMemberTeam();

        // Register an unrelated user and create a foreign team
        MvcResult otherReg = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Foreign User",
                                "email", "foreign-" + UUID.randomUUID() + "@test.local",
                                "password", "pass1234"
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        Cookie foreignCookie = otherReg.getResponse().getCookie("ao_session");

        MvcResult foreignTeamRes = mockMvc.perform(post("/api/teams")
                        .cookie(foreignCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("name", "Foreign Team"))))
                .andExpect(status().isCreated())
                .andReturn();
        String foreignTeamId = objectMapper.readTree(foreignTeamRes.getResponse().getContentAsString()).get("id").asText();

        mockMvc.perform(get("/api/realtime/stream")
                        .param("projectId", f.projectId)
                        .param("teamId", foreignTeamId)
                        .cookie(f.ownerCookie))
                .andExpect(status().isForbidden());
    }

    @Test
    void projectSettingsRejectSsrfChatWebhookUrls() throws Exception {
        Fixture f = setupTwoMemberTeam();

        for (String badUrl : new String[]{
                "http://127.0.0.1:8080/internal",
                "https://169.254.169.254/latest/meta-data/",
                "https://10.0.0.1/hook",
                "https://100.64.0.1/hook",
                "https://[::ffff:127.0.0.1]/hook",
                "http://hooks.slack.com/services/TEST/TEST/TEST"
        }) {
            mockMvc.perform(patch("/api/projects/{id}/settings", f.projectId)
                            .cookie(f.ownerCookie)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("chatWebhookUrl", badUrl))))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        }
    }

    private Fixture setupTwoMemberTeam() throws Exception {
        String ownerEmail = "owner-" + UUID.randomUUID() + "@test.local";
        MvcResult ownerReg = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Owner Chat",
                                "email", ownerEmail,
                                "password", "pass1234"
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        Cookie ownerCookie = ownerReg.getResponse().getCookie("ao_session");
        String ownerUserId = objectMapper.readTree(ownerReg.getResponse().getContentAsString()).get("id").asText();

        String devEmail = "dev-" + UUID.randomUUID() + "@test.local";
        MvcResult devReg = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Lucia Dev",
                                "email", devEmail,
                                "password", "pass1234"
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        Cookie devCookie = devReg.getResponse().getCookie("ao_session");
        String devUserId = objectMapper.readTree(devReg.getResponse().getContentAsString()).get("id").asText();

        MvcResult teamRes = mockMvc.perform(post("/api/teams")
                        .cookie(ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("name", "Chat Team"))))
                .andExpect(status().isCreated())
                .andReturn();
        String teamId = objectMapper.readTree(teamRes.getResponse().getContentAsString()).get("id").asText();

        // Invite dev by code
        MvcResult invRes = mockMvc.perform(post("/api/teams/{id}/invitations", teamId)
                        .cookie(ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "type", "CODE",
                                "role", "DEV"
                        ))))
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
                                "name", "Chat Project",
                                "projectKey", "CHT",
                                "methodology", "SCRUM",
                                "useBasicTemplate", false
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode proj = objectMapper.readTree(projRes.getResponse().getContentAsString());

        return new Fixture(ownerCookie, ownerUserId, devCookie, devUserId, teamId, proj.get("id").asText());
    }

    private record Fixture(
            Cookie ownerCookie,
            String ownerUserId,
            Cookie devCookie,
            String devUserId,
            String teamId,
            String projectId
    ) {
    }
}
