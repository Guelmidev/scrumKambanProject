package com.agileorganizer.calendar;

import com.agileorganizer.calendar.dto.CalendarEventResponse;
import com.agileorganizer.calendar.dto.CalendarFeedTokenResponse;
import com.agileorganizer.calendar.dto.CalendarResponse;
import com.agileorganizer.calendar.dto.CreateCalendarEventRequest;
import com.agileorganizer.calendar.dto.UpdateCalendarEventRequest;
import com.agileorganizer.security.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.UUID;

@RestController
public class CalendarController {

    private final CalendarService calendarService;
    private final IcalFeedService icalFeedService;

    public CalendarController(CalendarService calendarService, IcalFeedService icalFeedService) {
        this.calendarService = calendarService;
        this.icalFeedService = icalFeedService;
    }

    @GetMapping("/api/calendar/ical-token")
    public CalendarFeedTokenResponse getIcalToken(@AuthenticationPrincipal AuthenticatedUser principal) {
        return icalFeedService.getOrCreateToken(principal.id());
    }

    @PostMapping("/api/calendar/ical-token/regenerate")
    public CalendarFeedTokenResponse regenerateIcalToken(@AuthenticationPrincipal AuthenticatedUser principal) {
        return icalFeedService.regenerateToken(principal.id());
    }

    @GetMapping(value = "/api/calendar/ical/{token}.ics", produces = "text/calendar;charset=UTF-8")
    public ResponseEntity<String> getIcalFeed(@PathVariable String token,
                                              @RequestParam(required = false) String lang) {
        String ics = icalFeedService.buildIcalFeed(token, lang);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_TYPE, "text/calendar; charset=utf-8")
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"agile-organizer.ics\"")
                .body(ics);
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
