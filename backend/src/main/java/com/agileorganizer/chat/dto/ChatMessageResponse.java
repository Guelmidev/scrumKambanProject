package com.agileorganizer.chat.dto;

import com.agileorganizer.chat.ChatChannelType;
import com.agileorganizer.chat.ChatMessage;

import java.time.Instant;
import java.util.UUID;

public record ChatMessageResponse(
        UUID id,
        UUID teamId,
        ChatChannelType channelType,
        UUID projectId,
        UUID channelId,
        UUID senderId,
        String senderName,
        String senderAvatarUrl,
        UUID recipientId,
        String recipientName,
        String content,
        Instant createdAt,
        Instant updatedAt
) {
    public static ChatMessageResponse from(ChatMessage m) {
        return new ChatMessageResponse(
                m.getId(),
                m.getTeam().getId(),
                m.getChannelType(),
                m.getProjectId(),
                m.getChannelId(),
                m.getSender().getId(),
                m.getSender().getName(),
                m.getSender().getAvatarUrl(),
                m.getRecipient() != null ? m.getRecipient().getId() : null,
                m.getRecipient() != null ? m.getRecipient().getName() : null,
                m.getContent(),
                m.getCreatedAt(),
                m.getUpdatedAt()
        );
    }
}
