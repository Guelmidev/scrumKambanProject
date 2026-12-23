package com.agileorganizer.chat.dto;

import com.agileorganizer.chat.ChatChannelType;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record MarkChatReadRequest(
        @NotNull ChatChannelType channelType,
        UUID peerId,
        UUID projectId,
        UUID channelId
) {
}
