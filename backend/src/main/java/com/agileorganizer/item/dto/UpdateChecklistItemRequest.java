package com.agileorganizer.item.dto;

import jakarta.validation.constraints.Size;

public record UpdateChecklistItemRequest(
        @Size(min = 1, max = 255, message = "El texto debe tener entre 1 y 255 caracteres.")
        String text,
        Boolean isCompleted,
        Integer position
) {
}
