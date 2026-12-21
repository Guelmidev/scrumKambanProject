package com.agileorganizer.item.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateChecklistItemRequest(
        @NotBlank(message = "El texto del ítem es obligatorio.")
        @Size(max = 255, message = "El texto no puede superar los 255 caracteres.")
        String text,
        Integer position
) {
}
