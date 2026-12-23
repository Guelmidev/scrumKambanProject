package com.agileorganizer;

import com.agileorganizer.media.ItemAttachment;
import com.agileorganizer.media.ItemAttachmentRepository;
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

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = "app.storage.dir=target/test-uploads")
@Transactional
class MediaAndWorkflowIntegrationTest {

    // Minimal valid 1x1 PNG header + body bytes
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
    void attachmentsCoverAndSvgRejection() throws Exception {
        Fixture f = setupProjectFixture();
        String itemId = createItem(f.ownerCookie, f.projectId, "Pantalla de login", List.of("login", "oauth"));

        // Reject SVG upload
        MockMultipartFile svgFile = new MockMultipartFile(
                "file", "evil.svg", "image/svg+xml",
                "<svg onload='alert(1)'/>".getBytes(StandardCharsets.UTF_8)
        );
        mockMvc.perform(multipart("/api/items/{id}/attachments", itemId)
                        .file(svgFile)
                        .cookie(f.ownerCookie))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("UNSUPPORTED_MEDIA_TYPE"));

        // Reject bogus commentId on attachment upload
        MockMultipartFile pngFile = new MockMultipartFile(
                "file", "captura.png", "image/png", VALID_PNG
        );
        mockMvc.perform(multipart("/api/items/{id}/attachments", itemId)
                        .file(pngFile)
                        .param("commentId", UUID.randomUUID().toString())
                        .cookie(f.ownerCookie))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        // Upload valid PNG
        MvcResult uploadRes = mockMvc.perform(multipart("/api/items/{id}/attachments", itemId)
                        .file(pngFile)
                        .cookie(f.ownerCookie))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.originalFilename").value("captura.png"))
                .andExpect(jsonPath("$.isImage").value(true))
                .andReturn();
        String attachmentId = objectMapper.readTree(uploadRes.getResponse().getContentAsString()).get("id").asText();

        // Set as cover
        mockMvc.perform(patch("/api/items/{id}/cover", itemId)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("attachmentId", attachmentId))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.coverAttachmentId").value(attachmentId))
                .andExpect(jsonPath("$.coverUrl").value("/api/attachments/" + attachmentId + "/download"))
                .andExpect(jsonPath("$.attachmentCount").value(1));

        // Download attachment returns X-Content-Type-Options: nosniff
        mockMvc.perform(get("/api/attachments/{id}/download", attachmentId).cookie(f.ownerCookie))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(content().contentType("image/png"));

        // Private attachment must NOT be exposed through public branding endpoint
        ItemAttachment saved = attachmentRepository.findById(UUID.fromString(attachmentId)).orElseThrow();
        mockMvc.perform(get("/api/media/files/{key}", saved.getStorageKey()).cookie(f.ownerCookie))
                .andExpect(status().isNotFound());

        // Delete attachment clears coverAttachmentId
        mockMvc.perform(delete("/api/attachments/{id}", attachmentId).cookie(f.ownerCookie))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/items/{id}", itemId).cookie(f.ownerCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.coverAttachmentId").value(nullValue()))
                .andExpect(jsonPath("$.attachmentCount").value(0));
    }

    @Test
    void avatarUploadAndDelete() throws Exception {
        Fixture f = setupProjectFixture();
        MockMultipartFile pngFile = new MockMultipartFile(
                "file", "avatar.png", "image/png", VALID_PNG
        );

        MvcResult res = mockMvc.perform(multipart("/api/users/me/avatar")
                        .file(pngFile)
                        .cookie(f.ownerCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.avatarUrl").value(startsWith("/api/media/files/")))
                .andReturn();
        String avatarUrl = objectMapper.readTree(res.getResponse().getContentAsString()).get("avatarUrl").asText();

        mockMvc.perform(get(avatarUrl).cookie(f.ownerCookie))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Content-Type-Options", "nosniff"));

        mockMvc.perform(delete("/api/users/me/avatar").cookie(f.ownerCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.avatarUrl").value(nullValue()));
    }

    @Test
    void audioWebmUsesDistinctWebaExtensionAndContentType() throws Exception {
        Fixture f = setupProjectFixture();
        String itemId = createItem(f.ownerCookie, f.projectId, "Nota de voz", List.of("audio"));
        MockMultipartFile audioFile = new MockMultipartFile(
                "file", "voz.webm", "audio/webm", new byte[]{0x1A, 0x45, (byte) 0xDF, (byte) 0xA3, 0x01, 0x02}
        );

        MvcResult uploadRes = mockMvc.perform(multipart("/api/items/{id}/attachments", itemId)
                        .file(audioFile)
                        .cookie(f.ownerCookie))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.mimeType").value("audio/webm"))
                .andReturn();
        String attachmentId = objectMapper.readTree(uploadRes.getResponse().getContentAsString()).get("id").asText();
        ItemAttachment saved = attachmentRepository.findById(UUID.fromString(attachmentId)).orElseThrow();
        org.junit.jupiter.api.Assertions.assertTrue(saved.getStorageKey().endsWith(".weba"),
                "Expected audio/webm to use .weba extension, got: " + saved.getStorageKey());
    }

    @Test
    void unassignSprintAndConvertRetroActionItem() throws Exception {
        Fixture f = setupProjectFixture();

        // Create PLANNED sprint
        MvcResult sprintRes = mockMvc.perform(post("/api/projects/{id}/sprints", f.projectId)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Sprint 1",
                                "goal", "Probar flujo",
                                "startDate", "2026-12-01",
                                "endDate", "2026-12-15"
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        String sprintId = objectMapper.readTree(sprintRes.getResponse().getContentAsString()).get("id").asText();

        // Create item in planned sprint and unassign it cleanly
        MvcResult itemRes = mockMvc.perform(post("/api/projects/{id}/items", f.projectId)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", "Mover fuera de sprint",
                                "status", "TODO",
                                "sprintId", sprintId
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        String itemId = objectMapper.readTree(itemRes.getResponse().getContentAsString()).get("id").asText();

        mockMvc.perform(patch("/api/items/{id}", itemId)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("unassignSprint", true))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sprintId").value(nullValue()))
                .andExpect(jsonPath("$.status").value("BACKLOG"));

        // Create ACTION_ITEM retro note and convert it
        MvcResult noteRes = mockMvc.perform(post("/api/sprints/{id}/retro", sprintId)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "category", "ACTION_ITEM",
                                "content", "Automatizar pruebas E2E de login"
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        String noteId = objectMapper.readTree(noteRes.getResponse().getContentAsString()).get("id").asText();

        mockMvc.perform(post("/api/sprints/{sprintId}/retro/{noteId}/convert", sprintId, noteId)
                        .cookie(f.ownerCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.convertedItemId").isNotEmpty())
                .andExpect(jsonPath("$.convertedItemKey").isNotEmpty());
    }

    @Test
    void githubDryRunAndDeliveriesEndpoint() throws Exception {
        Fixture f = setupProjectFixture();
        String itemId = createItem(f.ownerCookie, f.projectId, "Integrar pagos con Stripe", List.of("stripe", "pagos"));
        mockMvc.perform(patch("/api/items/{id}/transition", itemId)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("targetStatus", "TODO"))))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/projects/{id}/github/dry-run", f.projectId)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "commitMessage", "feat: integrar pagos stripe checkout"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.decision").value("LINKED"))
                .andExpect(jsonPath("$.bestMatch.itemId").value(itemId));

        mockMvc.perform(get("/api/projects/{id}/github/deliveries", f.projectId).cookie(f.ownerCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray());
    }

    private Fixture setupProjectFixture() throws Exception {
        String email = "owner-" + UUID.randomUUID() + "@test.local";
        MvcResult reg = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Owner Test",
                                "email", email,
                                "password", "pass1234"
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        Cookie cookie = reg.getResponse().getCookie("ao_session");

        MvcResult teamRes = mockMvc.perform(post("/api/teams")
                        .cookie(cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("name", "Team Media"))))
                .andExpect(status().isCreated())
                .andReturn();
        String teamId = objectMapper.readTree(teamRes.getResponse().getContentAsString()).get("id").asText();

        MvcResult projRes = mockMvc.perform(post("/api/teams/{id}/projects", teamId)
                        .cookie(cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Media Project",
                                "projectKey", "MED",
                                "methodology", "SCRUM",
                                "useBasicTemplate", false
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode projNode = objectMapper.readTree(projRes.getResponse().getContentAsString());
        return new Fixture(cookie, teamId, projNode.get("id").asText());
    }

    private String createItem(Cookie cookie, String projectId, String title, List<String> keywords) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/projects/{id}/items", projectId)
                        .cookie(cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", title,
                                "keywords", keywords,
                                "status", "BACKLOG"
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asText();
    }

    private record Fixture(Cookie ownerCookie, String teamId, String projectId) {
    }
}
