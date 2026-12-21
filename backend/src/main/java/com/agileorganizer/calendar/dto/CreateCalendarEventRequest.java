package com.agileorganizer.calendar.dto;

import com.agileorganizer.calendar.CalendarEventType;
import com.agileorganizer.calendar.RecurrenceRule;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record CreateCalendarEventRequest(
        @NotBlank(message = "El título del evento es obligatorio.")
        @Size(max = 150, message = "El título no puede superar los 150 caracteres.")
        String title,
        @NotNull(message = "El tipo de evento es obligatorio.")
        CalendarEventType type,
        @NotNull(message = "La fecha de inicio (startAt) es obligatoria.")
        Instant startAt,
        @NotNull(message = "La fecha de fin (endAt) es obligatoria.")
        Instant endAt,
        RecurrenceRule recurrenceRule,
        LocalDate recurrenceUntil,
        @Size(max = 20, message = "El color no puede superar los 20 caracteres.")
        String color,
        UUID sprintId
) {
}
