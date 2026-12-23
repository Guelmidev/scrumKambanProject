package com.agileorganizer.media.dto;

import com.agileorganizer.media.ItemAttachment;

import java.time.Instant;
import java.util.UUID;

public record AttachmentResponse(
        UUID id,
        UUID itemId,
        UUID commentId,
        UUID uploadedById,
        String uploadedByName,
        String originalFilename,
        String mimeType,
        Long sizeBytes,
        String downloadUrl,
        boolean isImage,
        Instant createdAt
) {
    public static AttachmentResponse from(ItemAttachment attachment) {
        String mime = attachment.getMimeType() != null ? attachment.getMimeType() : "";
        boolean image = mime.startsWith("image/");
        return new AttachmentResponse(
                attachment.getId(),
                attachment.getItem().getId(),
                attachment.getCommentId(),
                attachment.getUploadedBy().getId(),
                attachment.getUploadedBy().getName(),
                attachment.getOriginalFilename(),
                mime,
                attachment.getSizeBytes(),
                "/api/attachments/" + attachment.getId() + "/download",
                image,
                attachment.getCreatedAt()
        );
    }
}
