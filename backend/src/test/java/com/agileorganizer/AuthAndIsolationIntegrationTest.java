package com.agileorganizer;

import com.agileorganizer.security.OAuth2SuccessHandler;
import com.agileorganizer.user.AuthProvider;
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
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class AuthAndIsolationIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private OAuth2SuccessHandler oAuth2SuccessHandler;

    @Test
    void unauthenticatedAccessReturns401WithUniformError() throws Exception {
        mockMvc.perform(get("/api/users/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.actionHint").exists());
    }

    @Test
    void registerLoginMeUpdateLogoutFlow() throws Exception {
        String email = "alice-" + UUID.randomUUID() + "@example.com";

        MvcResult regResult = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Alice",
                                "email", email,
                                "password", "secret123"
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.authProvider").value("LOCAL"))
                .andExpect(jsonPath("$.themePreference").value("SYSTEM"))
                .andReturn();

        Cookie sessionCookie = regResult.getResponse().getCookie("ao_session");
        assertNotNull(sessionCookie);
        assertTrue(sessionCookie.isHttpOnly());

        // Duplicate email -> 409
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Alice 2",
                                "email", email,
                                "password", "secret123"
                        ))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_ALREADY_EXISTS"));

        // GET /api/users/me with cookie
        mockMvc.perform(get("/api/users/me").cookie(sessionCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Alice"));

        // PATCH /api/users/me
        mockMvc.perform(patch("/api/users/me")
                        .cookie(sessionCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Alice Updated",
                                "githubUsername", "alice-gh",
                                "themePreference", "DARK"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Alice Updated"))
                .andExpect(jsonPath("$.githubUsername").value("alice-gh"))
                .andExpect(jsonPath("$.themePreference").value("DARK"));

        // Login with wrong password -> 401
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", email,
                                "password", "wrongpass"
                        ))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

        // Login with valid credentials
        MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", email,
                                "password", "secret123"
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        assertNotNull(loginResult.getResponse().getCookie("ao_session"));

        // Logout clears cookie
        MvcResult logoutResult = mockMvc.perform(post("/api/auth/logout"))
                .andExpect(status().isNoContent())
                .andReturn();
        Cookie cleared = logoutResult.getResponse().getCookie("ao_session");
        assertNotNull(cleared);
        assertEquals(0, cleared.getMaxAge());
    }

    @Test
    void registerResolvesPendingEmailInvitation() throws Exception {
        Cookie ownerCookie = registerAndGetCookie("Owner", "owner-" + UUID.randomUUID() + "@example.com");
        String inviteeEmail = "invitee-" + UUID.randomUUID() + "@example.com";

        MvcResult teamResult = mockMvc.perform(post("/api/teams")
                        .cookie(ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("name", "Alpha Team"))))
                .andExpect(status().isCreated())
                .andReturn();
        String teamId = objectMapper.readTree(teamResult.getResponse().getContentAsString()).get("id").asText();

        mockMvc.perform(post("/api/teams/{id}/invitations", teamId)
                        .cookie(ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "type", "EMAIL",
                                "role", "DEV",
                                "targetEmail", inviteeEmail
                        ))))
                .andExpect(status().isCreated());

        Cookie inviteeCookie = registerAndGetCookie("Invitee", inviteeEmail);

        mockMvc.perform(get("/api/teams").cookie(inviteeCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(teamId))
                .andExpect(jsonPath("$[0].myRole").value("DEV"));
    }

    @Test
    void oauth2SuccessHandlerLinksExistingEmailAndCreatesNewGoogleUser() throws Exception {
        // 1. Existing LOCAL user linked by email without losing passwordHash
        String existingEmail = "local-" + UUID.randomUUID() + "@example.com";
        registerAndGetCookie("Local User", existingEmail);
        User before = userRepository.findByEmailIgnoreCase(existingEmail).orElseThrow();
        String originalHash = before.getPasswordHash();

        OAuth2User existingOAuthUser = new DefaultOAuth2User(
                List.of(),
                Map.of("sub", "google-1", "email", existingEmail, "name", "Local User", "picture", "https://img/a.png"),
                "sub"
        );
        OAuth2AuthenticationToken existingAuth = new OAuth2AuthenticationToken(existingOAuthUser, List.of(), "google");

        MockHttpServletResponse res1 = new MockHttpServletResponse();
        oAuth2SuccessHandler.onAuthenticationSuccess(new MockHttpServletRequest(), res1, existingAuth);
        assertEquals("http://localhost:5173/auth/callback", res1.getRedirectedUrl());
        assertNotNull(res1.getHeader("Set-Cookie"));
        assertTrue(res1.getHeader("Set-Cookie").contains("ao_session="));
        assertTrue(res1.getHeader("Set-Cookie").contains("HttpOnly"));

        User after = userRepository.findByEmailIgnoreCase(existingEmail).orElseThrow();
        assertEquals(before.getId(), after.getId());
        assertEquals(originalHash, after.getPasswordHash());
        assertEquals("https://img/a.png", after.getAvatarUrl());

        // 2. Brand new Google user created with authProvider = GOOGLE and null passwordHash
        String googleEmail = "newgoogle-" + UUID.randomUUID() + "@example.com";
        OAuth2User newOAuthUser = new DefaultOAuth2User(
                List.of(),
                Map.of("sub", "google-2", "email", googleEmail, "name", "New Google", "picture", "https://img/b.png"),
                "sub"
        );
        OAuth2AuthenticationToken newAuth = new OAuth2AuthenticationToken(newOAuthUser, List.of(), "google");

        MockHttpServletResponse res2 = new MockHttpServletResponse();
        oAuth2SuccessHandler.onAuthenticationSuccess(new MockHttpServletRequest(), res2, newAuth);
        assertEquals("http://localhost:5173/auth/callback", res2.getRedirectedUrl());

        User created = userRepository.findByEmailIgnoreCase(googleEmail).orElseThrow();
        assertEquals(AuthProvider.GOOGLE, created.getAuthProvider());
        assertNull(created.getPasswordHash());
    }

    @Test
    void crossTeamIsolationReturnsNotTeamMember() throws Exception {
        Cookie ownerCookie = registerAndGetCookie("Owner", "owner-iso-" + UUID.randomUUID() + "@example.com");
        Cookie outsiderCookie = registerAndGetCookie("Outsider", "outsider-" + UUID.randomUUID() + "@example.com");

        MvcResult teamResult = mockMvc.perform(post("/api/teams")
                        .cookie(ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("name", "Secret Team"))))
                .andExpect(status().isCreated())
                .andReturn();
        String teamId = objectMapper.readTree(teamResult.getResponse().getContentAsString()).get("id").asText();

        MvcResult projectResult = mockMvc.perform(post("/api/teams/{id}/projects", teamId)
                        .cookie(ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Private Project",
                                "projectKey", "PRV",
                                "methodology", "SCRUM",
                                "useBasicTemplate", true
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.invitationCode").isNotEmpty())
                .andReturn();
        JsonNode projectJson = objectMapper.readTree(projectResult.getResponse().getContentAsString());
        String projectId = projectJson.get("id").asText();

        mockMvc.perform(get("/api/projects/{id}", projectId).cookie(outsiderCookie))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_TEAM_MEMBER"));

        mockMvc.perform(get("/api/projects/{id}/items", projectId).cookie(outsiderCookie))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_TEAM_MEMBER"));
    }

    private Cookie registerAndGetCookie(String name, String email) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", name,
                                "email", email,
                                "password", "password123"
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        return result.getResponse().getCookie("ao_session");
    }
}
