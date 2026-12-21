package com.agileorganizer.calendar.dto;

import com.agileorganizer.calendar.CalendarEvent;
import com.agileorganizer.calendar.CalendarEventType;
import com.agileorganizer.calendar.RecurrenceRule;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record CalendarEventResponse(
        UUID id,
        UUID projectId,
        UUID sprintId,
        String title,
        CalendarEventType type,
        Instant startAt,
        Instant endAt,
        RecurrenceRule recurrenceRule,
        LocalDate recurrenceUntil,
        String color,
        UUID createdBy
) {
    public static CalendarEventResponse from(CalendarEvent e) {
        return new CalendarEventResponse(
                e.getId(),
                e.getProject().getId(),
                e.getSprint() != null ? e.getSprint().getId() : null,
                e.getTitle(),
                e.getType(),
                e.getStartAt(),
                e.getEndAt(),
                e.getRecurrenceRule(),
                e.getRecurrenceUntil(),
                e.getColor(),
                e.getCreatedBy().getId()
        );
    }
}
