package com.agileorganizer.chat.dto;

import com.agileorganizer.chat.ChatChannelType;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record ChatTypingRequest(
        @NotNull ChatChannelType channelType,
        UUID recipientId,
        UUID projectId,
        UUID channelId
) {
}
