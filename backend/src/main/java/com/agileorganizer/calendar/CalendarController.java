package com.agileorganizer.calendar;

import com.agileorganizer.calendar.dto.CalendarEventResponse;
import com.agileorganizer.calendar.dto.CalendarResponse;
import com.agileorganizer.calendar.dto.CreateCalendarEventRequest;
import com.agileorganizer.calendar.dto.UpdateCalendarEventRequest;
import com.agileorganizer.security.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.UUID;

@RestController
public class CalendarController {

    private final CalendarService calendarService;

    public CalendarController(CalendarService calendarService) {
        this.calendarService = calendarService;
    }

    @GetMapping("/api/projects/{projectId}/calendar")
    public CalendarResponse getCalendar(@PathVariable UUID projectId,
                                        @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
                                        @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
                                        @AuthenticationPrincipal AuthenticatedUser principal) {
        return calendarService.getProjectCalendar(projectId, principal.id(), from, to);
    }

    @PostMapping("/api/projects/{projectId}/events")
    public ResponseEntity<CalendarEventResponse> createEvent(@PathVariable UUID projectId,
                                                             @AuthenticationPrincipal AuthenticatedUser principal,
                                                             @Valid @RequestBody CreateCalendarEventRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(calendarService.createEvent(projectId, principal.id(), request));
    }

    @PatchMapping("/api/events/{eventId}")
    public CalendarEventResponse updateEvent(@PathVariable UUID eventId,
                                             @AuthenticationPrincipal AuthenticatedUser principal,
                                             @Valid @RequestBody UpdateCalendarEventRequest request) {
        return calendarService.updateEvent(eventId, principal.id(), request);
    }

    @DeleteMapping("/api/events/{eventId}")
    public ResponseEntity<Void> deleteEvent(@PathVariable UUID eventId,
                                            @AuthenticationPrincipal AuthenticatedUser principal) {
        calendarService.deleteEvent(eventId, principal.id());
        return ResponseEntity.noContent().build();
    }
}
