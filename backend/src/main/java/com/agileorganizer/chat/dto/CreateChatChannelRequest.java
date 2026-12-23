package com.agileorganizer.chat.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

public record CreateChatChannelRequest(
        @NotBlank(message = "El nombre del canal es obligatorio.")
        @Size(min = 2, max = 60, message = "El nombre debe tener entre 2 y 60 caracteres.")
        String name,
        @Size(max = 255)
        String description,
        Boolean isPrivate,
        List<UUID> memberIds
) {
}
