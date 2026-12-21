package com.agileorganizer.calendar.dto;

import com.agileorganizer.calendar.CalendarEventType;
import com.agileorganizer.calendar.RecurrenceRule;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.time.LocalDate;

public record UpdateCalendarEventRequest(
        @Size(min = 1, max = 150, message = "El título debe tener entre 1 y 150 caracteres.")
        String title,
        CalendarEventType type,
        Instant startAt,
        Instant endAt,
        RecurrenceRule recurrenceRule,
        LocalDate recurrenceUntil,
        @Size(max = 20, message = "El color no puede superar los 20 caracteres.")
        String color
) {
}
