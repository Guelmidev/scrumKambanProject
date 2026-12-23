package com.agileorganizer.project;

import com.agileorganizer.chat.ExternalChatWebhookService;
import com.agileorganizer.exception.BusinessException;
import com.agileorganizer.project.dto.CreateProjectRequest;
import com.agileorganizer.project.dto.ImportItemsResponse;
import com.agileorganizer.project.dto.ProjectResponse;
import com.agileorganizer.project.dto.UpdateProjectSettingsRequest;
import com.agileorganizer.security.AuthenticatedUser;
import com.agileorganizer.security.TeamAccessGuard;
import com.agileorganizer.team.TeamRole;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@RestController
public class ProjectController {

    private final ProjectService projectService;
    private final ProjectExportImportService exportImportService;
    private final ExternalChatWebhookService externalChatWebhookService;
    private final TeamAccessGuard teamAccessGuard;

    public ProjectController(ProjectService projectService,
                             ProjectExportImportService exportImportService,
                             ExternalChatWebhookService externalChatWebhookService,
                             TeamAccessGuard teamAccessGuard) {
        this.projectService = projectService;
        this.exportImportService = exportImportService;
        this.externalChatWebhookService = externalChatWebhookService;
        this.teamAccessGuard = teamAccessGuard;
    }

    @PostMapping("/api/teams/{teamId}/projects")
    public ResponseEntity<ProjectResponse> createProject(@PathVariable UUID teamId,
                                                         @AuthenticationPrincipal AuthenticatedUser principal,
                                                         @Valid @RequestBody CreateProjectRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(projectService.createProject(teamId, principal.id(), request));
    }

    @GetMapping("/api/projects/{id}")
    public ProjectResponse getProject(@PathVariable UUID id,
                                      @AuthenticationPrincipal AuthenticatedUser principal) {
        return projectService.getProject(id, principal.id());
    }

    @PatchMapping("/api/projects/{id}/settings")
    public ProjectResponse updateSettings(@PathVariable UUID id,
                                          @AuthenticationPrincipal AuthenticatedUser principal,
                                          @Valid @RequestBody UpdateProjectSettingsRequest request) {
        return projectService.updateSettings(id, principal.id(), request);
    }

    @DeleteMapping("/api/projects/{id}")
    public ResponseEntity<Void> deleteProject(@PathVariable UUID id,
                                              @AuthenticationPrincipal AuthenticatedUser principal) {
        projectService.deleteProject(id, principal.id());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/api/projects/{id}/export")
    public ResponseEntity<byte[]> exportProject(@PathVariable UUID id,
                                                @RequestParam(defaultValue = "json") String format,
                                                @AuthenticationPrincipal AuthenticatedUser principal) {
        byte[] content = exportImportService.exportProject(id, principal.id(), format);
        boolean isCsv = "csv".equalsIgnoreCase(format.trim());
        MediaType mediaType = isCsv
                ? MediaType.parseMediaType("text/csv; charset=UTF-8")
                : MediaType.APPLICATION_JSON;
        String ext = format.trim().toLowerCase(Locale.ROOT);
        return ResponseEntity.ok()
                .contentType(mediaType)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"project-" + id + "." + ext + "\"")
                .body(content);
    }

    @PostMapping("/api/projects/{id}/import")
    public ImportItemsResponse importProject(@PathVariable UUID id,
                                             @AuthenticationPrincipal AuthenticatedUser principal,
                                             @RequestHeader(value = HttpHeaders.CONTENT_TYPE, required = false) String contentType,
                                             @RequestBody String rawBody) {
        return exportImportService.importProject(id, principal.id(), rawBody, contentType);
    }

    @PostMapping("/api/projects/{id}/chat-webhook/test")
    public Map<String, Object> testChatWebhook(@PathVariable UUID id,
                                               @AuthenticationPrincipal AuthenticatedUser principal) {
        TeamAccessGuard.ProjectContext ctx = teamAccessGuard.requireProjectRole(
                id, principal.id(), TeamRole.OWNER, TeamRole.PO, TeamRole.SM);
        String url = ctx.project().getChatWebhookUrl();
        if (url == null || url.isBlank()) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "WEBHOOK_NOT_CONFIGURED",
                    "No hay ninguna URL de webhook de Teams/Slack configurada.",
                    "Pega la URL de tu Incoming Webhook y guarda los ajustes primero."
            );
        }
        try {
            int status = externalChatWebhookService.sendSync(
                    url,
                    "Prueba de conexión desde Agile Organizer — proyecto: " + ctx.project().getName()
            );
            return Map.of("delivered", status >= 200 && status < 300, "httpStatus", status);
        } catch (Exception ex) {
            throw new BusinessException(
                    HttpStatus.BAD_GATEWAY,
                    "WEBHOOK_DELIVERY_FAILED",
                    "No se pudo entregar el mensaje al webhook: " + ex.getMessage(),
                    "Verifica que la URL sea accesible y válida para Teams/Slack."
            );
        }
    }
}
