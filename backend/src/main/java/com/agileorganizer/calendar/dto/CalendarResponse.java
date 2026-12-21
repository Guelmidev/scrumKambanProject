package com.agileorganizer.calendar.dto;

import java.time.Instant;
import java.util.List;

public record CalendarResponse(
        Instant from,
        Instant to,
        List<CalendarEntryResponse> items
) {
}
