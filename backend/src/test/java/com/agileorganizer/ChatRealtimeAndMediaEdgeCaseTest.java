package com.agileorganizer;

import com.agileorganizer.chat.ChatService;
import com.agileorganizer.chat.MentionParser;
import com.agileorganizer.media.ItemAttachment;
import com.agileorganizer.media.ItemAttachmentRepository;
import com.agileorganizer.team.TeamMember;
import com.agileorganizer.user.User;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = "app.storage.dir=target/test-uploads-iter3")
@Transactional
class ChatRealtimeAndMediaEdgeCaseTest {

    private static final byte[] VALID_PNG = new byte[]{
            (byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A,
            0x00, 0x00, 0x00, 0x0D, 'I', 'H', 'D', 'R',
            0x00, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x01,
            0x08, 0x06, 0x00, 0x00, 0x00, 0x1F, 0x15, (byte) 0xC4, (byte) 0x89
    };

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ItemAttachmentRepository attachmentRepository;

    @Test
    void privateChannelBlocksNonMembersFromReadingPostingMarkReadAndTyping() throws Exception {
        TeamFixture f = setupTeamWithOwnerAndDev();

        // Owner creates a private channel without dev
        MvcResult createRes = mockMvc.perform(post("/api/teams/{id}/chat/channels", f.teamId)
                        .cookie(f.owner.cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Solo Dirección",
                                "description", "Canal restringido",
                                "isPrivate", true
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("solo-direccion"))
                .andExpect(jsonPath("$.isPrivate").value(true))
                .andReturn();
        String privateChannelId = objectMapper.readTree(createRes.getResponse().getContentAsString()).get("id").asText();

        // Non-member DEV cannot list, read, post, markRead, or sendTyping
        mockMvc.perform(get("/api/teams/{id}/chat/channels", f.teamId).cookie(f.dev.cookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));

        mockMvc.perform(get("/api/teams/{id}/chat/messages", f.teamId)
                        .param("channel", "CHANNEL")
                        .param("channelId", privateChannelId)
                        .cookie(f.dev.cookie))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN_CHANNEL"));

        mockMvc.perform(post("/api/teams/{id}/chat/messages", f.teamId)
                        .cookie(f.dev.cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "channelType", "CHANNEL",
                                "channelId", privateChannelId,
                                "content", "Intento de acceso"
                        ))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN_CHANNEL"));

        mockMvc.perform(post("/api/teams/{id}/chat/read", f.teamId)
                        .cookie(f.dev.cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "channelType", "CHANNEL",
                                "channelId", privateChannelId
                        ))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN_CHANNEL"));

        mockMvc.perform(post("/api/teams/{id}/chat/typing", f.teamId)
                        .cookie(f.dev.cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "channelType", "CHANNEL",
                                "channelId", privateChannelId
                        ))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN_CHANNEL"));

        // Owner posts in private channel; DEV's unread count must remain 0
        mockMvc.perform(post("/api/teams/{id}/chat/messages", f.teamId)
                        .cookie(f.owner.cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "channelType", "CHANNEL",
                                "channelId", privateChannelId,
                                "content", "Mensaje secreto"
                        ))))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/teams/{id}/chat/unread", f.teamId).cookie(f.dev.cookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalUnread").value(0));
    }

    @Test
    void dmConversationIsSymmetricAndDuplicateChannelNameRejected() throws Exception {
        TeamFixture f = setupTeamWithOwnerAndDev();

        // Owner sends DM to dev; both directions share the same conversation view
        mockMvc.perform(post("/api/teams/{id}/chat/messages", f.teamId)
                        .cookie(f.owner.cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "channelType", "DM",
                                "recipientId", f.dev.id,
                                "content", "Hola desde owner"
                        ))))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/teams/{id}/chat/messages", f.teamId)
                        .cookie(f.dev.cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "channelType", "DM",
                                "recipientId", f.owner.id,
                                "content", "Hola desde dev"
                        ))))
                .andExpect(status().isCreated());

        // Both owner and dev see the exact same 2 DM messages in order
        mockMvc.perform(get("/api/teams/{id}/chat/messages", f.teamId)
                        .param("channel", "DM")
                        .param("peerId", f.dev.id)
                        .cookie(f.owner.cookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].content").value("Hola desde owner"))
                .andExpect(jsonPath("$[1].content").value("Hola desde dev"));

        mockMvc.perform(get("/api/teams/{id}/chat/messages", f.teamId)
                        .param("channel", "DM")
                        .param("peerId", f.owner.id)
                        .cookie(f.dev.cookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].content").value("Hola desde owner"))
                .andExpect(jsonPath("$[1].content").value("Hola desde dev"));

        // Creating duplicate channel name (case/accent insensitive) returns 409
        mockMvc.perform(post("/api/teams/{id}/chat/channels", f.teamId)
                        .cookie(f.owner.cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("name", "Diseño"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("diseno"));

        mockMvc.perform(post("/api/teams/{id}/chat/channels", f.teamId)
                        .cookie(f.owner.cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("name", "DISENO"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CHANNEL_ALREADY_EXISTS"));

        // Reserved channel name 'general' is rejected
        mockMvc.perform(post("/api/teams/{id}/chat/channels", f.teamId)
                        .cookie(f.owner.cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("name", "general"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    void unreadCountsExcludeOwnMessagesAndHandleEmptyChannelsAndMarkRead() throws Exception {
        TeamFixture f = setupTeamWithOwnerAndDev();

        // Empty team has 0 unread for both users
        mockMvc.perform(get("/api/teams/{id}/chat/unread", f.teamId).cookie(f.owner.cookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalUnread").value(0));

        // Owner posts in TEAM -> owner still has 0 unread, dev has 1 unread
        mockMvc.perform(post("/api/teams/{id}/chat/messages", f.teamId)
                        .cookie(f.owner.cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "channelType", "TEAM",
                                "content", "Mensaje propio"
                        ))))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/teams/{id}/chat/unread", f.teamId).cookie(f.owner.cookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalUnread").value(0));

        mockMvc.perform(get("/api/teams/{id}/chat/unread", f.teamId).cookie(f.dev.cookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalUnread").value(1))
                .andExpect(jsonPath("$.byScope.TEAM").value(1));

        // Dev marks TEAM read twice (idempotent) -> unread stays 0
        mockMvc.perform(post("/api/teams/{id}/chat/read", f.teamId)
                        .cookie(f.dev.cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("channelType", "TEAM"))))
                .andExpect(status().isNoContent());

        mockMvc.perform(post("/api/teams/{id}/chat/read", f.teamId)
                        .cookie(f.dev.cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("channelType", "TEAM"))))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/teams/{id}/chat/unread", f.teamId).cookie(f.dev.cookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalUnread").value(0));

        // Mark read with missing scope parameter returns 400
        mockMvc.perform(post("/api/teams/{id}/chat/read", f.teamId)
                        .cookie(f.dev.cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("channelType", "DM"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    void mentionParserHandlesMultipleUnknownPunctuationCaseAndDuplicates() {
        User alice = buildUser("Alice Pérez", "alice.perez@example.com", "alice_gh");
        User bob = buildUser("Bob Martin", "bob@example.com", "bob-dev");
        User self = buildUser("Carlos Ruiz", "carlos@example.com", "carlos");

        List<TeamMember> members = List.of(
                buildMember(alice),
                buildMember(bob),
                buildMember(self)
        );

        String content = "Hola @ALICE, @alice_gh! También @bob-dev. (@unknown_user) y @carlos.";
        List<User> resolved = MentionParser.resolveMentionedUsers(content, members, self.getId());

        assertThat(resolved)
                .extracting(User::getId)
                .containsExactlyInAnyOrder(alice.getId(), bob.getId());

        // Blank content or empty members returns empty list
        assertThat(MentionParser.resolveMentionedUsers("   ", members, null)).isEmpty();
        assertThat(MentionParser.resolveMentionedUsers("@alice", List.of(), null)).isEmpty();
        assertThat(MentionParser.resolveMentionedUsers(null, members, null)).isEmpty();
    }

    @Test
    void mediaValidationRejectsDisallowedTypesSpoofedMagicAndSanitizesTraversalFilenames() throws Exception {
        TeamFixture f = setupTeamWithOwnerAndDev();
        UserSession outsider = registerUser("Outsider Media", "outsider-m-" + UUID.randomUUID() + "@test.local");
        String itemId = createItem(f.owner.cookie, f.projectId, "Tarea media");

        // Disallowed HTML extension / MIME
        MockMultipartFile htmlFile = new MockMultipartFile(
                "file", "index.html", "text/html",
                "<script>alert(1)</script>".getBytes(StandardCharsets.UTF_8)
        );
        mockMvc.perform(multipart("/api/items/{id}/attachments", itemId)
                        .file(htmlFile)
                        .cookie(f.owner.cookie))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("UNSUPPORTED_MEDIA_TYPE"));

        // Disallowed executable MIME
        MockMultipartFile exeFile = new MockMultipartFile(
                "file", "payload.exe", "application/octet-stream",
                new byte[]{0x4D, 0x5A, 0x00, 0x01, 0x02}
        );
        mockMvc.perform(multipart("/api/items/{id}/attachments", itemId)
                        .file(exeFile)
                        .cookie(f.owner.cookie))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("UNSUPPORTED_MEDIA_TYPE"));

        // Spoofed PNG (wrong magic bytes)
        MockMultipartFile fakePng = new MockMultipartFile(
                "file", "fake.png", "image/png",
                "not a real png file".getBytes(StandardCharsets.UTF_8)
        );
        mockMvc.perform(multipart("/api/items/{id}/attachments", itemId)
                        .file(fakePng)
                        .cookie(f.owner.cookie))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_FILE_SIGNATURE"));

        // Path traversal filename is sanitized and stored safely under UUID key
        MockMultipartFile traversalPng = new MockMultipartFile(
                "file", "../../etc/passwd.png", "image/png", VALID_PNG
        );
        MvcResult uploadRes = mockMvc.perform(multipart("/api/items/{id}/attachments", itemId)
                        .file(traversalPng)
                        .cookie(f.owner.cookie))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.originalFilename").value("passwd.png"))
                .andReturn();
        String attachmentId = objectMapper.readTree(uploadRes.getResponse().getContentAsString()).get("id").asText();
        ItemAttachment saved = attachmentRepository.findById(UUID.fromString(attachmentId)).orElseThrow();
        assertThat(saved.getStorageKey()).doesNotContain("..").doesNotContain("/").doesNotContain("\\");

        // Cross-team outsider cannot download attachment
        mockMvc.perform(get("/api/attachments/{id}/download", attachmentId).cookie(outsider.cookie))
                .andExpect(status().isForbidden());

        // Missing attachment returns 404
        mockMvc.perform(get("/api/attachments/{id}/download", UUID.randomUUID()).cookie(f.owner.cookie))
                .andExpect(status().isNotFound());
    }

    @Test
    void activityTimelineAndDailyStandupHandleEmptyProjectAndCrossTeamIsolation() throws Exception {
        TeamFixture f = setupTeamWithOwnerAndDev();
        UserSession outsider = registerUser("Outsider Act", "outsider-a-" + UUID.randomUUID() + "@test.local");

        // Empty project activity returns array (200)
        mockMvc.perform(get("/api/projects/{id}/activity", f.projectId)
                        .param("limit", "500") // clamped to 100
                        .cookie(f.owner.cookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray());

        // Empty project daily standup returns empty sections & markdown
        mockMvc.perform(get("/api/projects/{id}/daily-standup", f.projectId)
                        .param("scope", "invalid_scope") // defaults to "me"
                        .cookie(f.owner.cookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.scope").value("me"))
                .andExpect(jsonPath("$.yesterday", hasSize(0)))
                .andExpect(jsonPath("$.today", hasSize(0)))
                .andExpect(jsonPath("$.blockers", hasSize(0)));

        // Cross-team outsider is blocked from project activity & daily standup
        mockMvc.perform(get("/api/projects/{id}/activity", f.projectId).cookie(outsider.cookie))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/projects/{id}/daily-standup", f.projectId)
                        .param("scope", "team")
                        .cookie(outsider.cookie))
                .andExpect(status().isForbidden());

        // Item activity: outsider blocked, missing item returns 404
        String itemId = createItem(f.owner.cookie, f.projectId, "Actividad test");
        mockMvc.perform(get("/api/items/{id}/activity", itemId).cookie(outsider.cookie))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/items/{id}/activity", UUID.randomUUID()).cookie(f.owner.cookie))
                .andExpect(status().isNotFound());
    }

    private User buildUser(String name, String email, String githubUsername) {
        User u = new User();
        u.setId(UUID.randomUUID());
        u.setName(name);
        u.setEmail(email);
        u.setGithubUsername(githubUsername);
        return u;
    }

    private TeamMember buildMember(User user) {
        TeamMember tm = new TeamMember();
        tm.setUser(user);
        return tm;
    }

    private TeamFixture setupTeamWithOwnerAndDev() throws Exception {
        UserSession owner = registerUser("Owner Edge", "owner-e-" + UUID.randomUUID() + "@test.local");
        UserSession dev = registerUser("Dev Edge", "dev-e-" + UUID.randomUUID() + "@test.local");

        MvcResult teamRes = mockMvc.perform(post("/api/teams")
                        .cookie(owner.cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("name", "Edge Team"))))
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
                                "name", "Edge Project",
                                "projectKey", "EDG",
                                "methodology", "SCRUM",
                                "useBasicTemplate", false
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode proj = objectMapper.readTree(projRes.getResponse().getContentAsString());

        return new TeamFixture(owner, dev, teamId, proj.get("id").asText());
    }

    private UserSession registerUser(String name, String email) throws Exception {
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
        return new UserSession(res.getResponse().getCookie("ao_session"), json.get("id").asText());
    }

    private String createItem(Cookie cookie, String projectId, String title) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/projects/{id}/items", projectId)
                        .cookie(cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", title,
                                "status", "BACKLOG"
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asText();
    }

    private record UserSession(Cookie cookie, String id) {
    }

    private record TeamFixture(UserSession owner, UserSession dev, String teamId, String projectId) {
    }
}
