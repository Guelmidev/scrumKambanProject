package com.agileorganizer.chat.dto;

import com.agileorganizer.chat.ChatChannelType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record SendChatMessageRequest(
        @NotNull(message = "El tipo de canal es obligatorio.")
        ChatChannelType channelType,
        UUID recipientId,
        UUID projectId,
        UUID channelId,
        @NotBlank(message = "El mensaje no puede estar vacío.")
        @Size(max = 4000, message = "El mensaje no puede superar los 4000 caracteres.")
        String content
) {
}
