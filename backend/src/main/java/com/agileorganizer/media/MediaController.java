package com.agileorganizer.media;

import com.agileorganizer.item.dto.BacklogItemResponse;
import com.agileorganizer.media.dto.AttachmentResponse;
import com.agileorganizer.media.dto.SetCoverRequest;
import com.agileorganizer.project.dto.ProjectResponse;
import com.agileorganizer.security.AuthenticatedUser;
import com.agileorganizer.user.dto.UserProfileResponse;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@RestController
public class MediaController {

    private final MediaService mediaService;

    public MediaController(MediaService mediaService) {
        this.mediaService = mediaService;
    }

    @PostMapping(value = "/api/items/{id}/attachments", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<AttachmentResponse> uploadAttachment(
            @PathVariable UUID id,
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "commentId", required = false) UUID commentId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(mediaService.uploadAttachment(id, commentId, principal.id(), file));
    }

    @GetMapping("/api/attachments/{attachmentId}/download")
    public ResponseEntity<Resource> downloadAttachment(
            @PathVariable UUID attachmentId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        MediaService.DownloadedFile file = mediaService.downloadAttachment(attachmentId, principal.id());
        String dispositionType = file.inline() ? "inline" : "attachment";
        String safeName = file.filename().replace("\"", "_");
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(file.mimeType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, dispositionType + "; filename=\"" + new String(safeName.getBytes(StandardCharsets.UTF_8), StandardCharsets.ISO_8859_1) + "\"")
                .header("X-Content-Type-Options", "nosniff")
                .body(file.resource());
    }

    @DeleteMapping("/api/attachments/{attachmentId}")
    public ResponseEntity<Void> deleteAttachment(
            @PathVariable UUID attachmentId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        mediaService.deleteAttachment(attachmentId, principal.id());
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/api/items/{id}/cover")
    public BacklogItemResponse setItemCover(
            @PathVariable UUID id,
            @RequestBody SetCoverRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return mediaService.setItemCover(id, request != null ? request.attachmentId() : null, principal.id());
    }

    @PostMapping(value = "/api/users/me/avatar", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public UserProfileResponse uploadAvatar(
            @RequestParam("file") MultipartFile file,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return mediaService.uploadAvatar(principal.id(), file);
    }

    @DeleteMapping("/api/users/me/avatar")
    public UserProfileResponse deleteAvatar(@AuthenticationPrincipal AuthenticatedUser principal) {
        return mediaService.deleteAvatar(principal.id());
    }

    @PostMapping(value = "/api/projects/{projectId}/logo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ProjectResponse uploadProjectLogo(
            @PathVariable UUID projectId,
            @RequestParam("file") MultipartFile file,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return mediaService.uploadProjectLogo(projectId, principal.id(), file);
    }

    @DeleteMapping("/api/projects/{projectId}/logo")
    public ProjectResponse deleteProjectLogo(
            @PathVariable UUID projectId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return mediaService.deleteProjectLogo(projectId, principal.id());
    }

    @PostMapping(value = "/api/projects/{projectId}/banner", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ProjectResponse uploadProjectBanner(
            @PathVariable UUID projectId,
            @RequestParam("file") MultipartFile file,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return mediaService.uploadProjectBanner(projectId, principal.id(), file);
    }

    @DeleteMapping("/api/projects/{projectId}/banner")
    public ProjectResponse deleteProjectBanner(
            @PathVariable UUID projectId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return mediaService.deleteProjectBanner(projectId, principal.id());
    }

    @GetMapping("/api/media/files/{storageKey}")
    public ResponseEntity<Resource> getBrandingFile(
            @PathVariable String storageKey,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        MediaService.DownloadedFile file = mediaService.loadBrandingFile(storageKey, principal.id());
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(file.mimeType()))
                .cacheControl(CacheControl.maxAge(1, TimeUnit.HOURS).cachePrivate())
                .header("X-Content-Type-Options", "nosniff")
                .body(file.resource());
    }
}
