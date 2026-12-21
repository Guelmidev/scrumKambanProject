package com.agileorganizer.sprint.dto;

import com.agileorganizer.sprint.RetroCategory;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record CreateRetroNoteRequest(
        @NotNull(message = "La categoría es obligatoria.")
        RetroCategory category,
        @NotBlank(message = "El contenido de la nota no puede estar vacío.")
        String content
) {
}
