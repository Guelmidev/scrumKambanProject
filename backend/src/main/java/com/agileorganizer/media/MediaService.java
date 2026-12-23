package com.agileorganizer.media;

import com.agileorganizer.exception.BusinessException;
import com.agileorganizer.item.BacklogItem;
import com.agileorganizer.item.BacklogItemRepository;
import com.agileorganizer.item.ItemService;
import com.agileorganizer.item.dto.BacklogItemResponse;
import com.agileorganizer.media.dto.AttachmentResponse;
import com.agileorganizer.project.Project;
import com.agileorganizer.project.ProjectRepository;
import com.agileorganizer.project.dto.ProjectResponse;
import com.agileorganizer.security.TeamAccessGuard;
import com.agileorganizer.team.InvitationStatus;
import com.agileorganizer.team.InvitationType;
import com.agileorganizer.team.TeamInvitation;
import com.agileorganizer.team.TeamInvitationRepository;
import com.agileorganizer.team.TeamRole;
import com.agileorganizer.user.User;
import com.agileorganizer.user.UserRepository;
import com.agileorganizer.user.dto.UserProfileResponse;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.Instant;
import java.util.UUID;

@Service
public class MediaService {

    private static final int MAX_ATTACHMENTS_PER_ITEM = 20;

    private final StorageService storageService;
    private final ItemAttachmentRepository attachmentRepository;
    private final BacklogItemRepository backlogItemRepository;
    private final UserRepository userRepository;
    private final ProjectRepository projectRepository;
    private final TeamInvitationRepository teamInvitationRepository;
    private final TeamAccessGuard teamAccessGuard;
    private final ItemService itemService;

    public MediaService(StorageService storageService,
                        ItemAttachmentRepository attachmentRepository,
                        BacklogItemRepository backlogItemRepository,
                        UserRepository userRepository,
                        ProjectRepository projectRepository,
                        TeamInvitationRepository teamInvitationRepository,
                        TeamAccessGuard teamAccessGuard,
                        ItemService itemService) {
        this.storageService = storageService;
        this.attachmentRepository = attachmentRepository;
        this.backlogItemRepository = backlogItemRepository;
        this.userRepository = userRepository;
        this.projectRepository = projectRepository;
        this.teamInvitationRepository = teamInvitationRepository;
        this.teamAccessGuard = teamAccessGuard;
        this.itemService = itemService;
    }

    @Transactional
    public AttachmentResponse uploadAttachment(UUID itemId, UUID commentId, UUID userId, MultipartFile file) {
        BacklogItem item = backlogItemRepository.findByIdAndDeletedAtIsNull(itemId)
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "Tarea no encontrada.",
                        "Recarga el tablero e inténtalo de nuevo."
                ));

        TeamAccessGuard.ProjectContext ctx = teamAccessGuard.requireProjectMembership(item.getProject().getId(), userId);

        long count = attachmentRepository.countByItemId(itemId);
        if (count >= MAX_ATTACHMENTS_PER_ITEM) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "ATTACHMENT_LIMIT_REACHED",
                    "La tarea ha alcanzado el máximo de " + MAX_ATTACHMENTS_PER_ITEM + " adjuntos.",
                    "Elimina algún adjunto existente antes de subir uno nuevo."
            );
        }

        StorageService.StoredFile stored = storageService.storeAttachment(file);

        ItemAttachment attachment = new ItemAttachment();
        attachment.setItem(item);
        attachment.setCommentId(commentId);
        attachment.setUploadedBy(ctx.membership().getUser());
        attachment.setOriginalFilename(stored.originalFilename());
        attachment.setStorageKey(stored.storageKey());
        attachment.setMimeType(stored.mimeType());
        attachment.setSizeBytes(stored.sizeBytes());
        attachment.setCreatedAt(Instant.now());

        attachment = attachmentRepository.saveAndFlush(attachment);
        return AttachmentResponse.from(attachment);
    }

    @Transactional(readOnly = true)
    public DownloadedFile downloadAttachment(UUID attachmentId, UUID userId) {
        ItemAttachment attachment = attachmentRepository.findById(attachmentId)
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "Adjunto no encontrado.",
                        "Puede que haya sido eliminado."
                ));

        teamAccessGuard.requireProjectMembership(attachment.getItem().getProject().getId(), userId);
        Resource resource = storageService.loadAsResource(attachment.getStorageKey());
        return new DownloadedFile(
                resource,
                attachment.getOriginalFilename(),
                attachment.getMimeType(),
                storageService.isInlineSafe(attachment.getMimeType())
        );
    }

    @Transactional
    public void deleteAttachment(UUID attachmentId, UUID userId) {
        ItemAttachment attachment = attachmentRepository.findById(attachmentId)
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "Adjunto no encontrado.",
                        "Puede que ya haya sido eliminado."
                ));

        BacklogItem item = attachment.getItem();
        TeamAccessGuard.ProjectContext ctx = teamAccessGuard.requireProjectMembership(item.getProject().getId(), userId);
        TeamRole role = ctx.membership().getRole();
        boolean isOwnerOrManager = role == TeamRole.OWNER || role == TeamRole.PO || role == TeamRole.SM;
        boolean isUploader = attachment.getUploadedBy().getId().equals(userId);

        if (!isOwnerOrManager && !isUploader) {
            throw new BusinessException(
                    HttpStatus.FORBIDDEN,
                    "FORBIDDEN_ROLE",
                    "Solo quien subió el adjunto o un OWNER/PO/SM puede eliminarlo.",
                    "Solicita ayuda a un responsable del equipo."
            );
        }

        if (attachmentId.equals(item.getCoverAttachmentId())) {
            item.setCoverAttachmentId(null);
            backlogItemRepository.saveAndFlush(item);
        }

        String storageKey = attachment.getStorageKey();
        attachmentRepository.delete(attachment);
        attachmentRepository.flush();
        storageService.deleteQuietly(storageKey);
    }

    @Transactional
    public BacklogItemResponse setItemCover(UUID itemId, UUID attachmentId, UUID userId) {
        BacklogItem item = backlogItemRepository.findByIdAndDeletedAtIsNull(itemId)
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "Tarea no encontrada.",
                        "Recarga el tablero e inténtalo de nuevo."
                ));

        teamAccessGuard.requireProjectMembership(item.getProject().getId(), userId);

        if (attachmentId == null) {
            item.setCoverAttachmentId(null);
            backlogItemRepository.saveAndFlush(item);
            return itemService.getItem(itemId, userId);
        }

        ItemAttachment attachment = attachmentRepository.findByIdAndItemId(attachmentId, itemId)
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "El adjunto no pertenece a esta tarea.",
                        "Sube primero la imagen a la tarea antes de usarla como portada."
                ));

        if (!StorageService.ALLOWED_IMAGE_MIMES.contains(attachment.getMimeType())) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "UNSUPPORTED_MEDIA_TYPE",
                    "Solo las imágenes PNG, JPEG, WebP o GIF pueden usarse como portada.",
                    "Selecciona una imagen válida como portada."
            );
        }

        item.setCoverAttachmentId(attachment.getId());
        backlogItemRepository.saveAndFlush(item);
        return itemService.getItem(itemId, userId);
    }

    @Transactional
    public UserProfileResponse uploadAvatar(UUID userId, MultipartFile file) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "Usuario no encontrado.",
                        "Vuelve a iniciar sesión."
                ));

        String oldKey = storageService.extractKeyFromUrl(user.getAvatarUrl());
        StorageService.StoredFile stored = storageService.storeImage(file);
        user.setAvatarUrl("/api/media/files/" + stored.storageKey());
        user = userRepository.saveAndFlush(user);
        storageService.deleteBrandingQuietly(oldKey);
        return UserProfileResponse.from(user);
    }

    @Transactional
    public UserProfileResponse deleteAvatar(UUID userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "Usuario no encontrado.",
                        "Vuelve a iniciar sesión."
                ));

        String oldKey = storageService.extractKeyFromUrl(user.getAvatarUrl());
        user.setAvatarUrl(null);
        user = userRepository.saveAndFlush(user);
        storageService.deleteBrandingQuietly(oldKey);
        return UserProfileResponse.from(user);
    }

    @Transactional
    public ProjectResponse uploadProjectLogo(UUID projectId, UUID userId, MultipartFile file) {
        TeamAccessGuard.ProjectContext ctx = teamAccessGuard.requireProjectRole(
                projectId, userId, TeamRole.OWNER, TeamRole.PO, TeamRole.SM);
        Project project = ctx.project();
        String oldKey = storageService.extractKeyFromUrl(project.getLogoUrl());
        StorageService.StoredFile stored = storageService.storeImage(file);
        project.setLogoUrl("/api/media/files/" + stored.storageKey());
        project = projectRepository.saveAndFlush(project);
        storageService.deleteBrandingQuietly(oldKey);
        return ProjectResponse.from(project, ctx.membership().getRole(), findLatestCode(project));
    }

    @Transactional
    public ProjectResponse deleteProjectLogo(UUID projectId, UUID userId) {
        TeamAccessGuard.ProjectContext ctx = teamAccessGuard.requireProjectRole(
                projectId, userId, TeamRole.OWNER, TeamRole.PO, TeamRole.SM);
        Project project = ctx.project();
        String oldKey = storageService.extractKeyFromUrl(project.getLogoUrl());
        project.setLogoUrl(null);
        project = projectRepository.saveAndFlush(project);
        storageService.deleteBrandingQuietly(oldKey);
        return ProjectResponse.from(project, ctx.membership().getRole(), findLatestCode(project));
    }

    @Transactional
    public ProjectResponse uploadProjectBanner(UUID projectId, UUID userId, MultipartFile file) {
        TeamAccessGuard.ProjectContext ctx = teamAccessGuard.requireProjectRole(
                projectId, userId, TeamRole.OWNER, TeamRole.PO, TeamRole.SM);
        Project project = ctx.project();
        String oldKey = storageService.extractKeyFromUrl(project.getBannerUrl());
        StorageService.StoredFile stored = storageService.storeImage(file);
        project.setBannerUrl("/api/media/files/" + stored.storageKey());
        project = projectRepository.saveAndFlush(project);
        storageService.deleteBrandingQuietly(oldKey);
        return ProjectResponse.from(project, ctx.membership().getRole(), findLatestCode(project));
    }

    @Transactional
    public ProjectResponse deleteProjectBanner(UUID projectId, UUID userId) {
        TeamAccessGuard.ProjectContext ctx = teamAccessGuard.requireProjectRole(
                projectId, userId, TeamRole.OWNER, TeamRole.PO, TeamRole.SM);
        Project project = ctx.project();
        String oldKey = storageService.extractKeyFromUrl(project.getBannerUrl());
        project.setBannerUrl(null);
        project = projectRepository.saveAndFlush(project);
        storageService.deleteBrandingQuietly(oldKey);
        return ProjectResponse.from(project, ctx.membership().getRole(), findLatestCode(project));
    }

    public DownloadedFile loadPublicBrandingFile(String storageKey) {
        Resource resource = storageService.loadBrandingAsResource(storageKey);
        String mime = storageService.detectContentType(storageKey);
        return new DownloadedFile(resource, storageKey, mime, storageService.isInlineSafe(mime));
    }

    private String findLatestCode(Project project) {
        return teamInvitationRepository.findFirstByTeamIdAndTypeAndStatus(
                        project.getTeam().getId(), InvitationType.CODE, InvitationStatus.ACTIVE)
                .map(TeamInvitation::getCode)
                .orElse(null);
    }

    public record DownloadedFile(Resource resource, String filename, String mimeType, boolean inline) {
    }
}
