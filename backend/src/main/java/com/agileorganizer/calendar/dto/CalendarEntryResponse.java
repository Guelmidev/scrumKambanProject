package com.agileorganizer.calendar.dto;

import com.agileorganizer.calendar.CalendarEventType;
import com.agileorganizer.calendar.RecurrenceRule;
import com.agileorganizer.item.ItemStatus;
import com.agileorganizer.item.ItemType;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record CalendarEntryResponse(
        String kind,
        UUID sourceId,
        UUID projectId,
        UUID sprintId,
        String title,
        String itemKey,
        CalendarEventType eventType,
        ItemType itemType,
        ItemStatus itemStatus,
        UUID assigneeId,
        Boolean isBlocked,
        String blockReason,
        boolean allDay,
        Instant startAt,
        Instant endAt,
        RecurrenceRule recurrenceRule,
        LocalDate recurrenceUntil,
        String color,
        String latestCommitUrl,
        boolean hasSuggestedCommits
) {
}
