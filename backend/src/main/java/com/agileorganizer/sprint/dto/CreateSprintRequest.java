package com.agileorganizer.sprint.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record CreateSprintRequest(
        @NotBlank(message = "El nombre del sprint es obligatorio.")
        @Size(max = 120, message = "El nombre del sprint no puede superar los 120 caracteres.")
        String name,
        String goal,
        @NotNull(message = "La fecha de inicio es obligatoria.")
        LocalDate startDate,
        @NotNull(message = "La fecha de fin es obligatoria.")
        LocalDate endDate
) {
}
