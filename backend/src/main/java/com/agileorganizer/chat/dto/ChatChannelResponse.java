package com.agileorganizer.chat.dto;

import com.agileorganizer.chat.ChatChannel;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record ChatChannelResponse(
        UUID id,
        UUID teamId,
        String name,
        String description,
        boolean isPrivate,
        UUID createdById,
        List<UUID> memberIds,
        Instant createdAt
) {
    public static ChatChannelResponse from(ChatChannel ch) {
        return new ChatChannelResponse(
                ch.getId(),
                ch.getTeam().getId(),
                ch.getName(),
                ch.getDescription(),
                Boolean.TRUE.equals(ch.getIsPrivate()),
                ch.getCreatedBy().getId(),
                ch.getMemberIds() != null ? List.copyOf(ch.getMemberIds()) : List.of(),
                ch.getCreatedAt()
        );
    }
}
