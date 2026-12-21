package com.agileorganizer.item.dto;

import jakarta.validation.constraints.NotBlank;

public record CreateCommentRequest(
        @NotBlank(message = "El contenido del comentario es obligatorio.")
        String content
) {
}
