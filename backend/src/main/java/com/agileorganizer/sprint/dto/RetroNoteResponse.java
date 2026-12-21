package com.agileorganizer.sprint.dto;

import com.agileorganizer.sprint.RetroCategory;
import com.agileorganizer.sprint.RetrospectiveNote;

import java.time.Instant;
import java.util.UUID;

public record RetroNoteResponse(
        UUID id,
        UUID sprintId,
        RetroCategory category,
        String content,
        UUID ownerId,
        String ownerName,
        Instant createdAt
) {
    public static RetroNoteResponse from(RetrospectiveNote n) {
        return new RetroNoteResponse(
                n.getId(),
                n.getSprint().getId(),
                n.getCategory(),
                n.getContent(),
                n.getOwner().getId(),
                n.getOwner().getName(),
                n.getCreatedAt()
        );
    }
}
