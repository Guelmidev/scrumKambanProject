package com.agileorganizer.audit.dto;

import com.agileorganizer.audit.AuditLog;

import java.time.Instant;
import java.util.UUID;

public record AuditLogResponse(
        UUID id,
        UUID projectId,
        UUID itemId,
        String itemKey,
        String itemTitle,
        UUID actorId,
        String actorName,
        String actorAvatarUrl,
        String field,
        String oldValue,
        String newValue,
        Instant createdAt
) {
    public static AuditLogResponse from(AuditLog log) {
        return new AuditLogResponse(
                log.getId(),
                log.getProject().getId(),
                log.getItem() != null ? log.getItem().getId() : null,
                log.getItem() != null ? log.getItem().getItemKey() : null,
                log.getItem() != null ? log.getItem().getTitle() : null,
                log.getActor() != null ? log.getActor().getId() : null,
                log.getActor() != null ? log.getActor().getName() : "Sistema",
                log.getActor() != null ? log.getActor().getAvatarUrl() : null,
                log.getField(),
                log.getOldValue(),
                log.getNewValue(),
                log.getCreatedAt()
        );
    }
}
