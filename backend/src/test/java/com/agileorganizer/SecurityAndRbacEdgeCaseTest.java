package com.agileorganizer;

import com.agileorganizer.github.GitHubHmacVerifier;
import com.agileorganizer.notification.Notification;
import com.agileorganizer.notification.NotificationRepository;
import com.agileorganizer.notification.NotificationType;
import com.agileorganizer.team.TeamInvitation;
import com.agileorganizer.team.TeamInvitationRepository;
import com.agileorganizer.user.User;
import com.agileorganizer.user.UserRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.security.Keys;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.time.Instant;
import java.util.Date;
import java.util.Map;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class SecurityAndRbacEdgeCaseTest {

    private static final String WEBHOOK_SECRET = "edge-case-webhook-secret";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private GitHubHmacVerifier hmacVerifier;

    @Autowired
    private TeamInvitationRepository invitationRepository;

    @Autowired
    private NotificationRepository notificationRepository;

    @Autowired
    private UserRepository userRepository;

    @Value("${app.jwt.secret}")
    private String jwtSecret;

    // -------------------------------------------------------------------------
    // 1. Cross-team IDOR attempts
    // -------------------------------------------------------------------------

    @Test
    void crossTeamIdorOnActivitySprintsCalendarAndChatReturns403() throws Exception {
        UserSession owner = registerUser("OwnerA", "idor-owner-" + UUID.randomUUID() + "@example.com");
        UserSession outsider = registerUser("OutsiderB", "idor-out-" + UUID.randomUUID() + "@example.com");

        String teamId = createTeam(owner.cookie, "Team A");
        String projectId = createProject(owner.cookie, teamId, "Project A", "PA");
        String itemId = createItem(owner.cookie, projectId, "Secret Task", "TODO");
        String sprintId = createSprint(owner.cookie, projectId, "Sprint 1");
        String eventId = createCalendarEvent(owner.cookie, projectId, "Planning");
        String channelId = createChatChannel(owner.cookie, teamId, "general-secret");

        // Project activity & Item activity
        mockMvc.perform(get("/api/projects/{projectId}/activity", projectId).cookie(outsider.cookie))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_TEAM_MEMBER"));

        mockMvc.perform(get("/api/items/{itemId}/activity", itemId).cookie(outsider.cookie))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_TEAM_MEMBER"));

        // Sprints & retro
        mockMvc.perform(get("/api/projects/{projectId}/sprints", projectId).cookie(outsider.cookie))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_TEAM_MEMBER"));

        mockMvc.perform(get("/api/sprints/{sprintId}/retro", sprintId).cookie(outsider.cookie))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_TEAM_MEMBER"));

        // Calendar & events
        mockMvc.perform(get("/api/projects/{projectId}/calendar", projectId)
                        .cookie(outsider.cookie)
                        .param("from", "2026-01-01T00:00:00Z")
                        .param("to", "2026-12-31T23:59:59Z"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_TEAM_MEMBER"));

        mockMvc.perform(patch("/api/events/{eventId}", eventId)
                        .cookie(outsider.cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("title", "Hacked"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_TEAM_MEMBER"));

        mockMvc.perform(delete("/api/events/{eventId}", eventId).cookie(outsider.cookie))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_TEAM_MEMBER"));

        // Chat channels & messages
        mockMvc.perform(get("/api/teams/{teamId}/chat/channels", teamId).cookie(outsider.cookie))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_TEAM_MEMBER"));

        mockMvc.perform(get("/api/teams/{teamId}/chat/messages", teamId).cookie(outsider.cookie))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_TEAM_MEMBER"));

        mockMvc.perform(delete("/api/chat/channels/{channelId}", channelId).cookie(outsider.cookie))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_TEAM_MEMBER"));
    }

    @Test
    void userCannotMarkAnotherUsersNotificationAsRead() throws Exception {
        UserSession owner = registerUser("NotifOwner", "notif-o-" + UUID.randomUUID() + "@example.com");
        UserSession other = registerUser("NotifOther", "notif-x-" + UUID.randomUUID() + "@example.com");

        User ownerEntity = userRepository.findById(UUID.fromString(owner.id)).orElseThrow();
        Notification n = new Notification();
        n.setUser(ownerEntity);
        n.setType(NotificationType.MENTIONED);
        n.setMessage("Private notification");
        n.setTargetUrl("/notifications");
        n.setIsRead(false);
        n = notificationRepository.save(n);

        mockMvc.perform(patch("/api/notifications/{id}/read", n.getId()).cookie(other.cookie))
                .andExpect(status().is4xxClientError());
    }

    // -------------------------------------------------------------------------
    // 2. RBAC enforcement edge cases (DEV attempting privileged mutations)
    // -------------------------------------------------------------------------

    @Test
    void devCannotPerformOwnerPoSmMutations() throws Exception {
        UserSession owner = registerUser("RbacOwner", "rbac-o-" + UUID.randomUUID() + "@example.com");
        UserSession dev = registerUser("RbacDev", "rbac-d-" + UUID.randomUUID() + "@example.com");

        String teamId = createTeam(owner.cookie, "RBAC Team");
        String code = createCodeInvitation(owner.cookie, teamId, "DEV", null);
        acceptCodeInvitation(dev.cookie, code);

        String projectId = createProject(owner.cookie, teamId, "RBAC Project", "RBAC");
        String sprintId = createSprint(owner.cookie, projectId, "Sprint 1");

        // DEV cannot update project settings
        mockMvc.perform(patch("/api/projects/{id}/settings", projectId)
                        .cookie(dev.cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("wipReviewLimit", 99))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN_ROLE"));

        // DEV cannot delete project
        mockMvc.perform(delete("/api/projects/{id}", projectId).cookie(dev.cookie))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN_ROLE"));

        // DEV cannot test chat webhook
        mockMvc.perform(post("/api/projects/{id}/chat-webhook/test", projectId).cookie(dev.cookie))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN_ROLE"));

        // DEV cannot create, start, or close sprints
        mockMvc.perform(post("/api/projects/{projectId}/sprints", projectId)
                        .cookie(dev.cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Rogue Sprint",
                                "startDate", "2026-12-01",
                                "endDate", "2026-12-14"
                        ))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN_ROLE"));

        mockMvc.perform(post("/api/sprints/{sprintId}/start", sprintId).cookie(dev.cookie))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN_ROLE"));

        mockMvc.perform(post("/api/sprints/{sprintId}/close", sprintId).cookie(dev.cookie))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN_ROLE"));

        // DEV cannot create invitations, change roles, or delete team
        mockMvc.perform(post("/api/teams/{id}/invitations", teamId)
                        .cookie(dev.cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("type", "CODE", "role", "DEV"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN_ROLE"));

        mockMvc.perform(patch("/api/teams/{id}/members/{userId}/role", teamId, dev.id)
                        .cookie(dev.cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("role", "OWNER"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN_ROLE"));

        mockMvc.perform(delete("/api/teams/{id}", teamId).cookie(dev.cookie))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN_ROLE"));
    }

    // -------------------------------------------------------------------------
    // 3. Auth / JWT edge cases
    // -------------------------------------------------------------------------

    @Test
    void malformedTamperedExpiredAndEmptyJwtCookiesReturn401() throws Exception {
        UserSession user = registerUser("JwtUser", "jwt-" + UUID.randomUUID() + "@example.com");
        String validToken = user.cookie.getValue();

        // Malformed token
        mockMvc.perform(get("/api/users/me").cookie(new Cookie("ao_session", "not-a-jwt")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

        // Empty token
        mockMvc.perform(get("/api/users/me").cookie(new Cookie("ao_session", "")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

        // Tampered signature
        String tampered = validToken.substring(0, validToken.length() - 2) + "xx";
        mockMvc.perform(get("/api/users/me").cookie(new Cookie("ao_session", tampered)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

        // Expired token signed with the real secret
        Key key = Keys.hmacShaKeyFor(jwtSecret.getBytes(StandardCharsets.UTF_8));
        String expiredToken = Jwts.builder()
                .setSubject(user.id)
                .claim("email", "jwt@example.com")
                .setIssuedAt(Date.from(Instant.now().minusSeconds(7200)))
                .setExpiration(Date.from(Instant.now().minusSeconds(3600)))
                .signWith(key, SignatureAlgorithm.HS256)
                .compact();
        mockMvc.perform(get("/api/users/me").cookie(new Cookie("ao_session", expiredToken)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void loginWithUnknownEmailReturns401AndCaseInsensitiveDuplicateRegisterReturns409() throws Exception {
        String email = "CaseUser-" + UUID.randomUUID() + "@Example.com";
        registerUser("Case User", email);

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Dup",
                                "email", email.toLowerCase(),
                                "password", "password123"
                        ))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_ALREADY_EXISTS"));

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "nobody-" + UUID.randomUUID() + "@example.com",
                                "password", "password123"
                        ))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    // -------------------------------------------------------------------------
    // 4. Invitation edge cases
    // -------------------------------------------------------------------------

    @Test
    void invalidExpiredAndExhaustedInvitationsAreRejected() throws Exception {
        UserSession owner = registerUser("InvOwner", "inve-o-" + UUID.randomUUID() + "@example.com");
        UserSession user1 = registerUser("InvU1", "inve-1-" + UUID.randomUUID() + "@example.com");
        UserSession user2 = registerUser("InvU2", "inve-2-" + UUID.randomUUID() + "@example.com");

        String teamId = createTeam(owner.cookie, "Inv Edge Team");

        // Invalid/unknown code
        mockMvc.perform(post("/api/invitations/accept")
                        .cookie(user1.cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("code", "DOES-NOT-EXIST"))))
                .andExpect(status().is4xxClientError());

        // Single-use invitation exhausted by user1, rejected for user2
        String singleUseCode = createCodeInvitation(owner.cookie, teamId, "DEV", 1);
        acceptCodeInvitation(user1.cookie, singleUseCode);

        mockMvc.perform(post("/api/invitations/accept")
                        .cookie(user2.cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("code", singleUseCode))))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("INVITATION_INVALID"));

        // Expired invitation
        String expiredCode = createCodeInvitation(owner.cookie, teamId, "DEV", null);
        TeamInvitation inv = invitationRepository.findByCodeIgnoreCase(expiredCode).orElseThrow();
        inv.setExpiresAt(Instant.now().minusSeconds(60));
        invitationRepository.save(inv);

        mockMvc.perform(post("/api/invitations/accept")
                        .cookie(user2.cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("code", expiredCode))))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("INVITATION_INVALID"));
    }

    // -------------------------------------------------------------------------
    // 5. GitHub webhook security edge cases
    // -------------------------------------------------------------------------

    @Test
    void webhookRejectsWrongSecretAndHandlesMalformedPayloadAndUnknownEvent() throws Exception {
        UserSession owner = registerUser("WhOwner", "wh-o-" + UUID.randomUUID() + "@example.com");
        String teamId = createTeam(owner.cookie, "WH Team");
        String projectId = createProject(owner.cookie, teamId, "WH Project", "WHP");

        mockMvc.perform(patch("/api/projects/{id}/settings", projectId)
                        .cookie(owner.cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("githubWebhookSecret", WEBHOOK_SECRET))))
                .andExpect(status().isOk());

        byte[] validPayload = "{\"ref\":\"refs/heads/main\",\"commits\":[]}".getBytes(StandardCharsets.UTF_8);

        // Wrong HMAC secret
        mockMvc.perform(post("/api/webhooks/github/{projectId}", projectId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-GitHub-Event", "push")
                        .header("X-GitHub-Delivery", "del-wrong-secret-" + UUID.randomUUID())
                        .header("X-Hub-Signature-256", hmacVerifier.sign(validPayload, "wrong-secret"))
                        .content(validPayload))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_WEBHOOK_SIGNATURE"));

        // Malformed JSON with valid HMAC signature
        byte[] malformed = "{not-valid-json".getBytes(StandardCharsets.UTF_8);
        mockMvc.perform(post("/api/webhooks/github/{projectId}", projectId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-GitHub-Event", "push")
                        .header("X-GitHub-Delivery", "del-bad-json-" + UUID.randomUUID())
                        .header("X-Hub-Signature-256", hmacVerifier.sign(malformed, WEBHOOK_SECRET))
                        .content(malformed))
                .andExpect(status().is4xxClientError());

        // Non-push event (ping) with valid signature -> 200 pong
        byte[] ping = "{\"zen\":\"Speak like a human.\"}".getBytes(StandardCharsets.UTF_8);
        mockMvc.perform(post("/api/webhooks/github/{projectId}", projectId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-GitHub-Event", "ping")
                        .header("X-GitHub-Delivery", "del-ping-" + UUID.randomUUID())
                        .header("X-Hub-Signature-256", hmacVerifier.sign(ping, WEBHOOK_SECRET))
                        .content(ping))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("pong"));

        // Non-existent projectId -> 404
        mockMvc.perform(post("/api/webhooks/github/{projectId}", UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-GitHub-Event", "push")
                        .header("X-GitHub-Delivery", "del-404-" + UUID.randomUUID())
                        .header("X-Hub-Signature-256", hmacVerifier.sign(validPayload, WEBHOOK_SECRET))
                        .content(validPayload))
                .andExpect(status().isNotFound());
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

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

    private String createCodeInvitation(Cookie ownerCookie, String teamId, String role, Integer maxUses) throws Exception {
        Map<String, Object> body = new java.util.LinkedHashMap<>();
        body.put("type", "CODE");
        body.put("role", role);
        if (maxUses != null) {
            body.put("maxUses", maxUses);
        }
        MvcResult invRes = mockMvc.perform(post("/api/teams/{id}/invitations", teamId)
                        .cookie(ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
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

    private String createItem(Cookie cookie, String projectId, String title, String status) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/projects/{id}/items", projectId)
                        .cookie(cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", title,
                                "status", status
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asText();
    }

    private String createSprint(Cookie cookie, String projectId, String name) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/projects/{projectId}/sprints", projectId)
                        .cookie(cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", name,
                                "startDate", "2026-12-01",
                                "endDate", "2026-12-14"
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asText();
    }

    private String createCalendarEvent(Cookie cookie, String projectId, String title) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/projects/{projectId}/events", projectId)
                        .cookie(cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", title,
                                "type", "PLANNING",
                                "startAt", "2026-12-15T10:00:00Z",
                                "endAt", "2026-12-15T11:00:00Z"
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asText();
    }

    private String createChatChannel(Cookie cookie, String teamId, String name) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/teams/{teamId}/chat/channels", teamId)
                        .cookie(cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("name", name))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asText();
    }

    private record UserSession(Cookie cookie, String id) {
    }
}
