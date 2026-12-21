package com.agileorganizer.calendar;

import org.springframework.stereotype.Component;

import java.time.*;
import java.util.ArrayList;
import java.util.List;

@Component
public class CalendarRecurrenceExpander {

    public record Occurrence(Instant startAt, Instant endAt) {
    }

    public List<Occurrence> expand(CalendarEvent event, Instant from, Instant to) {
        Instant baseStart = event.getStartAt();
        Instant baseEnd = event.getEndAt();
        Duration duration = Duration.between(baseStart, baseEnd);
        if (duration.isNegative()) {
            return List.of();
        }

        RecurrenceRule rule = event.getRecurrenceRule() != null ? event.getRecurrenceRule() : RecurrenceRule.NONE;
        if (rule == RecurrenceRule.NONE) {
            return overlaps(baseStart, baseEnd, from, to)
                    ? List.of(new Occurrence(baseStart, baseEnd))
                    : List.of();
        }

        LocalDate baseDate = baseStart.atZone(ZoneOffset.UTC).toLocalDate();
        LocalTime baseTime = baseStart.atZone(ZoneOffset.UTC).toLocalTime();
        LocalDate rangeStartDate = from.atZone(ZoneOffset.UTC).toLocalDate();
        LocalDate rangeEndDate = to.atZone(ZoneOffset.UTC).toLocalDate();

        // Start slightly before rangeStartDate in case a multi-day event started earlier and overlaps `from`
        long durationDays = Math.max(1L, duration.toDays() + 1L);
        LocalDate searchStart = rangeStartDate.minusDays(durationDays);
        if (searchStart.isBefore(baseDate)) {
            searchStart = baseDate;
        }

        LocalDate searchEnd = rangeEndDate;
        if (event.getRecurrenceUntil() != null && event.getRecurrenceUntil().isBefore(searchEnd)) {
            searchEnd = event.getRecurrenceUntil();
        }

        if (searchEnd.isBefore(baseDate) || searchEnd.isBefore(searchStart)) {
            return List.of();
        }

        List<Occurrence> occurrences = new ArrayList<>();
        LocalDate cursor = searchStart;

        if (rule == RecurrenceRule.WEEKLY) {
            long daysDiff = java.time.temporal.ChronoUnit.DAYS.between(baseDate, cursor);
            long remainder = daysDiff % 7;
            if (remainder != 0) {
                cursor = cursor.plusDays(7 - remainder);
            }
            while (!cursor.isAfter(searchEnd)) {
                Instant occStart = cursor.atTime(baseTime).toInstant(ZoneOffset.UTC);
                Instant occEnd = occStart.plus(duration);
                if (overlaps(occStart, occEnd, from, to)) {
                    occurrences.add(new Occurrence(occStart, occEnd));
                }
                cursor = cursor.plusWeeks(1);
            }
            return occurrences;
        }

        while (!cursor.isAfter(searchEnd)) {
            boolean matches = switch (rule) {
                case DAILY -> true;
                case WEEKDAYS -> {
                    DayOfWeek dow = cursor.getDayOfWeek();
                    yield dow != DayOfWeek.SATURDAY && dow != DayOfWeek.SUNDAY;
                }
                default -> false;
            };
            if (matches) {
                Instant occStart = cursor.atTime(baseTime).toInstant(ZoneOffset.UTC);
                Instant occEnd = occStart.plus(duration);
                if (overlaps(occStart, occEnd, from, to)) {
                    occurrences.add(new Occurrence(occStart, occEnd));
                }
            }
            cursor = cursor.plusDays(1);
        }
        return occurrences;
    }

    public static boolean overlaps(Instant startA, Instant endA, Instant from, Instant to) {
        return !endA.isBefore(from) && !startA.isAfter(to);
    }
}
