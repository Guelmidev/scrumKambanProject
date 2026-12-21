package com.agileorganizer.team.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateTeamRequest(
        @NotBlank(message = "El nombre del equipo es obligatorio.")
        @Size(max = 120, message = "El nombre del equipo no puede superar los 120 caracteres.")
        String name
) {
}
