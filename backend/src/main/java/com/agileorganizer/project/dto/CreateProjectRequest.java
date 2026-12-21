package com.agileorganizer.project.dto;

import com.agileorganizer.project.Methodology;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateProjectRequest(
        @NotBlank(message = "El nombre del proyecto es obligatorio.")
        @Size(max = 120, message = "El nombre no puede superar los 120 caracteres.")
        String name,
        @Size(max = 10, message = "projectKey no puede superar los 10 caracteres.")
        String projectKey,
        Methodology methodology,
        Boolean useBasicTemplate
) {
}
