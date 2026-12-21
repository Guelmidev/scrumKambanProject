package com.agileorganizer;

import com.agileorganizer.audit.AuditLogRepository;
import com.agileorganizer.github.GitHubCommitLinkRepository;
import com.agileorganizer.github.GitHubHmacVerifier;
import com.agileorganizer.notification.NotificationRepository;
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

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class GitHubWebhookIntegrationTest {

    private static final String WEBHOOK_SECRET = "test-gh-webhook-secret";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private GitHubHmacVerifier hmacVerifier;

    @Autowired
    private GitHubCommitLinkRepository commitLinkRepository;

    @Autowired
    private AuditLogRepository auditLogRepository;

    @Autowired
    private NotificationRepository notificationRepository;

    @Test
    void ca04_validPushLinksCommitAutoMovesToReviewAndExposesCommitUrlsInDtos() throws Exception {
        Fixture f = setupProjectWithDev("dev-ca04", "dev-ca04@example.com");

        String itemId = createItem(
                f.ownerCookie, f.projectId,
                "Implementar login con Google",
                "IN_PROGRESS",
                f.devId,
                List.of("login"),
                "2026-12-10T09:00:00Z",
                "2026-12-10T17:00:00Z"
        );

        String commitUrl = "https://github.com/org/repo/commit/1111222233334444";
        String compareUrl = "https://github.com/org/repo/compare/aaa...bbb";
        byte[] payload = buildMultiCommitPushPayload(
                "dev-ca04",
                "other@example.com",
                "refs/heads/feat/login",
                compareUrl,
                List.of(
                        Map.of(
                                "id", "0000111122223333",
                                "message", "chore: scaffolding",
                                "url", "https://github.com/org/repo/commit/0000111122223333",
                                "author", Map.of("username", "dev-ca04", "email", "other@example.com")
                        ),
                        Map.of(
                                "id", "1111222233334444",
                                "message", "fix: validacion en formulario de login",
                                "url", commitUrl,
                                "author", Map.of("username", "dev-ca04", "email", "other@example.com")
                        )
                )
        );

        mockMvc.perform(post("/api/webhooks/github/{projectId}", f.projectId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-GitHub-Event", "push")
                        .header("X-GitHub-Delivery", "del-ca04-" + UUID.randomUUID())
                        .header("X-Hub-Signature-256", hmacVerifier.sign(payload, WEBHOOK_SECRET))
                        .content(payload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("LINKED"))
                .andExpect(jsonPath("$.itemId").value(itemId))
                .andExpect(jsonPath("$.movedToReview").value(true));

        // Verify item transitioned to IN_REVIEW and DTO exposes latestCommitUrl (compareUrl prioritized)
        mockMvc.perform(get("/api/items/{id}", itemId).cookie(f.devCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_REVIEW"))
                .andExpect(jsonPath("$.latestCommitUrl").value(compareUrl))
                .andExpect(jsonPath("$.hasSuggestedCommits").value(false))
                .andExpect(jsonPath("$.commitLinks.length()").value(1))
                .andExpect(jsonPath("$.commitLinks[0].commitUrl").value(commitUrl))
                .andExpect(jsonPath("$.commitLinks[0].compareUrl").value(compareUrl))
                .andExpect(jsonPath("$.commitLinks[0].status").value("LINKED"))
                .andExpect(jsonPath("$.commitLinks[0].branch").value("feat/login"));

        // Verify Calendar DTO also exposes latestCommitUrl
        mockMvc.perform(get("/api/projects/{id}/calendar", f.projectId)
                        .cookie(f.devCookie)
                        .param("from", "2026-12-09T00:00:00Z")
                        .param("to", "2026-12-12T23:59:59Z"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].sourceId").value(itemId))
                .andExpect(jsonPath("$.items[0].latestCommitUrl").value(compareUrl))
                .andExpect(jsonPath("$.items[0].hasSuggestedCommits").value(false));
    }

    @Test
    void ca05_ambiguousPushCreatesSuggestedLinkWithoutMovingAndConfirmMovesToReview() throws Exception {
        Fixture f = setupProjectWithDev("dev-ca05", "dev-ca05@example.com");

        String item1 = createItem(
                f.ownerCookie, f.projectId,
                "Validar formulario de registro",
                "IN_PROGRESS",
                f.devId,
                List.of("formulario"),
                null, null
        );
        createItem(
                f.ownerCookie, f.projectId,
                "Validar formulario de perfil",
                "TODO",
                f.devId,
                List.of("formulario"),
                null, null
        );

        byte[] payload = buildSingleCommitPushPayload(
                "dev-ca05",
                "dev-ca05@example.com",
                "fix: corregir validacion del formulario",
                "https://github.com/org/repo/commit/aaaa1111"
        );

        MvcResult res = mockMvc.perform(post("/api/webhooks/github/{projectId}", f.projectId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-GitHub-Event", "push")
                        .header("X-GitHub-Delivery", "del-ca05-" + UUID.randomUUID())
                        .header("X-Hub-Signature-256", hmacVerifier.sign(payload, WEBHOOK_SECRET))
                        .content(payload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUGGESTED"))
                .andExpect(jsonPath("$.movedToReview").value(false))
                .andReturn();

        JsonNode json = objectMapper.readTree(res.getResponse().getContentAsString());
        String matchedItemId = json.get("itemId").asText();
        String linkId = json.get("linkId").asText();

        assertThat(matchedItemId).isEqualTo(item1);

        // Task must still be IN_PROGRESS and flagged hasSuggestedCommits = true
        mockMvc.perform(get("/api/items/{id}", matchedItemId).cookie(f.devCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.hasSuggestedCommits").value(true))
                .andExpect(jsonPath("$.latestCommitUrl").isEmpty());

        // Confirm in 1 click -> LINKED and moves to IN_REVIEW
        mockMvc.perform(post("/api/items/{id}/commits/{linkId}/confirm", matchedItemId, linkId)
                        .cookie(f.devCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_REVIEW"))
                .andExpect(jsonPath("$.hasSuggestedCommits").value(false))
                .andExpect(jsonPath("$.latestCommitUrl").value("https://github.com/org/repo/commit/aaaa1111"))
                .andExpect(jsonPath("$.commitLinks[0].status").value("LINKED"));
    }

    @Test
    void ca06_duplicateDeliveryIdIsIdempotent() throws Exception {
        Fixture f = setupProjectWithDev("dev-ca06", "dev-ca06@example.com");

        createItem(
                f.ownerCookie, f.projectId,
                "Implementar login con Google",
                "IN_PROGRESS",
                f.devId,
                List.of("login"),
                null, null
        );

        String deliveryId = "del-ca06-" + UUID.randomUUID();
        byte[] payload = buildSingleCommitPushPayload(
                "dev-ca06",
                "dev-ca06@example.com",
                "fix: validacion en formulario de login",
                "https://github.com/org/repo/commit/bbbb2222"
        );
        String signature = hmacVerifier.sign(payload, WEBHOOK_SECRET);

        mockMvc.perform(post("/api/webhooks/github/{projectId}", f.projectId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-GitHub-Event", "push")
                        .header("X-GitHub-Delivery", deliveryId)
                        .header("X-Hub-Signature-256", signature)
                        .content(payload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("LINKED"));

        long linksAfterFirst = commitLinkRepository.count();
        long auditsAfterFirst = auditLogRepository.count();
        long notificationsAfterFirst = notificationRepository.count();

        // Resend same delivery ID
        mockMvc.perform(post("/api/webhooks/github/{projectId}", f.projectId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-GitHub-Event", "push")
                        .header("X-GitHub-Delivery", deliveryId)
                        .header("X-Hub-Signature-256", signature)
                        .content(payload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("duplicate"));

        assertThat(commitLinkRepository.count()).isEqualTo(linksAfterFirst);
        assertThat(auditLogRepository.count()).isEqualTo(auditsAfterFirst);
        assertThat(notificationRepository.count()).isEqualTo(notificationsAfterFirst);
    }

    @Test
    void invalidOrMissingSignatureReturns401() throws Exception {
        Fixture f = setupProjectWithDev("dev-sig", "dev-sig@example.com");
        byte[] payload = buildSingleCommitPushPayload("dev-sig", "dev-sig@example.com", "fix: something", "https://github.com/o/r/c/1");

        mockMvc.perform(post("/api/webhooks/github/{projectId}", f.projectId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-GitHub-Event", "push")
                        .header("X-GitHub-Delivery", "del-bad-1")
                        .header("X-Hub-Signature-256", "sha256=invalid")
                        .content(payload))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_WEBHOOK_SIGNATURE"));

        mockMvc.perform(post("/api/webhooks/github/{projectId}", f.projectId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-GitHub-Event", "push")
                        .header("X-GitHub-Delivery", "del-bad-2")
                        .content(payload))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_WEBHOOK_SIGNATURE"));
    }

    @Test
    void externalAuthorIsIgnoredWith200() throws Exception {
        Fixture f = setupProjectWithDev("dev-known", "dev-known@example.com");
        createItem(f.ownerCookie, f.projectId, "Implementar login con Google", "IN_PROGRESS", f.devId, List.of("login"), null, null);

        byte[] payload = buildSingleCommitPushPayload(
                "stranger-user",
                "stranger@external.org",
                "fix: login con Google",
                "https://github.com/org/repo/commit/cccc3333"
        );

        long linksBefore = commitLinkRepository.count();
        mockMvc.perform(post("/api/webhooks/github/{projectId}", f.projectId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-GitHub-Event", "push")
                        .header("X-GitHub-Delivery", "del-ext-" + UUID.randomUUID())
                        .header("X-Hub-Signature-256", hmacVerifier.sign(payload, WEBHOOK_SECRET))
                        .content(payload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ignored"))
                .andExpect(jsonPath("$.reason").value("author_not_in_team"));

        assertThat(commitLinkRepository.count()).isEqualTo(linksBefore);
    }

    @Test
    void emailFallbackResolvesAuthorAndMatchesDoneItemByKeyWithoutReopening() throws Exception {
        String email = "fallback-" + UUID.randomUUID() + "@example.com";
        Fixture f = setupProjectWithDev("unrelated-gh-handle", email);

        String doneItemId = createItem(f.ownerCookie, f.projectId, "Tarea completada", "DONE", f.devId, List.of(), null, null);
        MvcResult itemRes = mockMvc.perform(get("/api/items/{id}", doneItemId).cookie(f.ownerCookie))
                .andExpect(status().isOk())
                .andReturn();
        String itemKey = objectMapper.readTree(itemRes.getResponse().getContentAsString()).get("itemKey").asText();

        byte[] payload = buildSingleCommitPushPayload(
                "different-username",
                email.toUpperCase(),
                "docs: referencia a " + itemKey,
                "https://github.com/org/repo/commit/dddd4444"
        );

        mockMvc.perform(post("/api/webhooks/github/{projectId}", f.projectId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-GitHub-Event", "push")
                        .header("X-GitHub-Delivery", "del-key-" + UUID.randomUUID())
                        .header("X-Hub-Signature-256", hmacVerifier.sign(payload, WEBHOOK_SECRET))
                        .content(payload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("LINKED"))
                .andExpect(jsonPath("$.itemId").value(doneItemId))
                .andExpect(jsonPath("$.movedToReview").value(false));

        mockMvc.perform(get("/api/items/{id}", doneItemId).cookie(f.ownerCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DONE"))
                .andExpect(jsonPath("$.latestCommitUrl").value("https://github.com/org/repo/commit/dddd4444"));
    }

    @Test
    void wipFullInReviewLinksCommitWithoutMovingAndNotifies() throws Exception {
        Fixture f = setupProjectWithDev("dev-wip", "dev-wip@example.com");

        // Set wipReviewLimit = 1 and occupy IN_REVIEW
        mockMvc.perform(patch("/api/projects/{id}/settings", f.projectId)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("wipReviewLimit", 1))))
                .andExpect(status().isOk());

        createItem(f.ownerCookie, f.projectId, "Ya en revision", "IN_REVIEW", f.devId, List.of(), null, null);
        String targetId = createItem(
                f.ownerCookie, f.projectId,
                "Implementar login con Google",
                "IN_PROGRESS",
                f.devId,
                List.of("login"),
                null, null
        );

        long notificationsBefore = notificationRepository.count();
        long auditsBefore = auditLogRepository.count();

        byte[] payload = buildSingleCommitPushPayload(
                "dev-wip",
                "dev-wip@example.com",
                "fix: validacion en formulario de login",
                "https://github.com/org/repo/commit/eeee5555"
        );

        mockMvc.perform(post("/api/webhooks/github/{projectId}", f.projectId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-GitHub-Event", "push")
                        .header("X-GitHub-Delivery", "del-wip-" + UUID.randomUUID())
                        .header("X-Hub-Signature-256", hmacVerifier.sign(payload, WEBHOOK_SECRET))
                        .content(payload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("LINKED"))
                .andExpect(jsonPath("$.movedToReview").value(false))
                .andExpect(jsonPath("$.wipBlocked").value(true));

        mockMvc.perform(get("/api/items/{id}", targetId).cookie(f.devCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.latestCommitUrl").value("https://github.com/org/repo/commit/eeee5555"));

        assertThat(notificationRepository.count()).isGreaterThan(notificationsBefore);
        assertThat(auditLogRepository.count()).isGreaterThan(auditsBefore + 1);
    }

    private byte[] buildSingleCommitPushPayload(String username, String email, String message, String url) throws Exception {
        Map<String, Object> commit = Map.of(
                "id", UUID.randomUUID().toString().replace("-", ""),
                "message", message,
                "url", url,
                "author", Map.of("username", username, "email", email)
        );
        Map<String, Object> payload = Map.of(
                "ref", "refs/heads/main",
                "pusher", Map.of("name", username, "email", email),
                "sender", Map.of("login", username),
                "commits", List.of(commit),
                "head_commit", commit
        );
        return objectMapper.writeValueAsString(payload).getBytes(StandardCharsets.UTF_8);
    }

    private byte[] buildMultiCommitPushPayload(String username, String email, String ref, String compareUrl,
                                               List<Map<String, Object>> commits) throws Exception {
        Map<String, Object> headCommit = commits.get(commits.size() - 1);
        Map<String, Object> payload = Map.of(
                "ref", ref,
                "compare", compareUrl,
                "pusher", Map.of("name", username, "email", email),
                "sender", Map.of("login", username),
                "commits", commits,
                "head_commit", headCommit
        );
        return objectMapper.writeValueAsString(payload).getBytes(StandardCharsets.UTF_8);
    }

    private Fixture setupProjectWithDev(String devGithubUsername, String devEmail) throws Exception {
        UserSession owner = registerUser("Owner", "owner-" + UUID.randomUUID() + "@example.com");
        UserSession dev = registerUser("Dev", devEmail);

        mockMvc.perform(patch("/api/users/me")
                        .cookie(dev.cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("githubUsername", devGithubUsername))))
                .andExpect(status().isOk());

        MvcResult teamRes = mockMvc.perform(post("/api/teams")
                        .cookie(owner.cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("name", "GH Team"))))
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
                                "name", "GH Project",
                                "projectKey", "GH",
                                "methodology", "SCRUM",
                                "useBasicTemplate", false
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        String projectId = objectMapper.readTree(projRes.getResponse().getContentAsString()).get("id").asText();

        mockMvc.perform(patch("/api/projects/{id}/settings", projectId)
                        .cookie(owner.cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "githubWebhookSecret", WEBHOOK_SECRET,
                                "autoMoveToReviewOnPush", true
                        ))))
                .andExpect(status().isOk());

        return new Fixture(owner.cookie, dev.cookie, dev.id, projectId);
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

    private String createItem(Cookie cookie, String projectId, String title, String status,
                              String assigneeId, List<String> keywords,
                              String scheduledStart, String scheduledEnd) throws Exception {
        Map<String, Object> body = new java.util.LinkedHashMap<>();
        body.put("title", title);
        body.put("status", status);
        body.put("assigneeId", assigneeId);
        body.put("keywords", keywords);
        if (scheduledStart != null) {
            body.put("scheduledStart", scheduledStart);
        }
        if (scheduledEnd != null) {
            body.put("scheduledEnd", scheduledEnd);
        }
        MvcResult result = mockMvc.perform(post("/api/projects/{id}/items", projectId)
                        .cookie(cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asText();
    }

    private record UserSession(Cookie cookie, String id) {
    }

    private record Fixture(Cookie ownerCookie, Cookie devCookie, String devId, String projectId) {
    }
}
