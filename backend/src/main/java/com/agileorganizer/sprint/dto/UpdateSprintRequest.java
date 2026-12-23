package com.agileorganizer.sprint.dto;

import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record UpdateSprintRequest(
        @Size(min = 1, max = 120, message = "El nombre del sprint debe tener entre 1 y 120 caracteres.")
        String name,
        @Size(max = 500, message = "El objetivo no puede superar los 500 caracteres.")
        String goal,
        LocalDate startDate,
        LocalDate endDate
) {
}
