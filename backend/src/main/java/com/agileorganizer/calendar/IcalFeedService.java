package com.agileorganizer.calendar;

import com.agileorganizer.calendar.dto.CalendarEntryResponse;
import com.agileorganizer.calendar.dto.CalendarFeedTokenResponse;
import com.agileorganizer.calendar.dto.CalendarResponse;
import com.agileorganizer.exception.BusinessException;
import com.agileorganizer.project.Project;
import com.agileorganizer.project.ProjectRepository;
import com.agileorganizer.team.TeamMember;
import com.agileorganizer.team.TeamMemberRepository;
import com.agileorganizer.user.User;
import com.agileorganizer.user.UserRepository;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

@Service
public class IcalFeedService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final DateTimeFormatter ICAL_UTC_FORMAT =
            DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC);
    private static final DateTimeFormatter ICAL_DATE_FORMAT =
            DateTimeFormatter.ofPattern("yyyyMMdd");

    private final UserRepository userRepository;
    private final TeamMemberRepository teamMemberRepository;
    private final ProjectRepository projectRepository;
    private final CalendarService calendarService;

    public IcalFeedService(UserRepository userRepository,
                           TeamMemberRepository teamMemberRepository,
                           ProjectRepository projectRepository,
                           CalendarService calendarService) {
        this.userRepository = userRepository;
        this.teamMemberRepository = teamMemberRepository;
        this.projectRepository = projectRepository;
        this.calendarService = calendarService;
    }

    @Transactional
    public CalendarFeedTokenResponse getOrCreateToken(UUID userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "Usuario no encontrado.",
                        "Inicia sesión nuevamente."
                ));
        String token = user.getCalendarFeedToken();
        if (token == null || token.isBlank()) {
            token = generateToken();
            user.setCalendarFeedToken(token);
            userRepository.save(user);
        }
        return toResponse(token);
    }

    @Transactional
    public CalendarFeedTokenResponse regenerateToken(UUID userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "Usuario no encontrado.",
                        "Inicia sesión nuevamente."
                ));
        String token = generateToken();
        user.setCalendarFeedToken(token);
        userRepository.save(user);
        return toResponse(token);
    }

    @Transactional(readOnly = true)
    public String buildIcalFeed(String token) {
        return buildIcalFeed(token, null);
    }

    @Transactional(readOnly = true)
    public String buildIcalFeed(String token, String langOverride) {
        if (token == null || token.isBlank()) {
            throw new BusinessException(
                    HttpStatus.NOT_FOUND,
                    "RESOURCE_NOT_FOUND",
                    "Feed de calendario no encontrado.",
                    "Genera un enlace válido desde la vista de Calendario."
            );
        }
        User user = userRepository.findByCalendarFeedToken(token)
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "Feed de calendario no encontrado o revocado.",
                        "Genera un enlace nuevo desde la vista de Calendario."
                ));

        Instant now = Instant.now();
        Instant from = now.minus(Duration.ofDays(30));
        Instant to = now.plus(Duration.ofDays(180));
        String dtStamp = ICAL_UTC_FORMAT.format(now);

        StringBuilder sb = new StringBuilder();
        appendLine(sb, "BEGIN:VCALENDAR");
        appendLine(sb, "VERSION:2.0");
        appendLine(sb, "PRODID:-//AgileOrganizer//CalendarFeed//ES");
        appendLine(sb, "CALSCALE:GREGORIAN");
        appendLine(sb, "METHOD:PUBLISH");
        appendLine(sb, "X-WR-CALNAME:Agile Organizer");

        List<UUID> teamIds = teamMemberRepository.findByUserId(user.getId()).stream()
                .map(TeamMember::getTeam)
                .map(t -> t.getId())
                .toList();

        if (!teamIds.isEmpty()) {
            List<Project> projects = projectRepository.findByTeamIdIn(teamIds);
            for (Project project : projects) {
                CalendarResponse cal = calendarService.getProjectCalendar(project.getId(), user.getId(), from, to);
                for (CalendarEntryResponse entry : cal.items()) {
                    appendEvent(sb, project, entry, dtStamp, langOverride);
                }
            }
        }

        appendLine(sb, "END:VCALENDAR");
        return sb.toString();
    }

    private void appendEvent(StringBuilder sb, Project project, CalendarEntryResponse entry, String dtStamp, String langOverride) {
        appendLine(sb, "BEGIN:VEVENT");
        appendLine(sb, "UID:" + entry.sourceId() + "-" + entry.startAt().getEpochSecond() + "@agile-organizer");
        appendLine(sb, "DTSTAMP:" + dtStamp);

        if (entry.allDay()) {
            LocalDate startDate = entry.startAt().atZone(ZoneOffset.UTC).toLocalDate();
            LocalDate endDate = entry.endAt().atZone(ZoneOffset.UTC).toLocalDate();
            if (!endDate.isAfter(startDate)) {
                endDate = startDate.plusDays(1);
            }
            appendLine(sb, "DTSTART;VALUE=DATE:" + ICAL_DATE_FORMAT.format(startDate));
            appendLine(sb, "DTEND;VALUE=DATE:" + ICAL_DATE_FORMAT.format(endDate));
        } else {
            appendLine(sb, "DTSTART:" + ICAL_UTC_FORMAT.format(entry.startAt()));
            Instant endAt = entry.endAt().isAfter(entry.startAt())
                    ? entry.endAt()
                    : entry.startAt().plus(Duration.ofHours(1));
            appendLine(sb, "DTEND:" + ICAL_UTC_FORMAT.format(endAt));
        }

        String prefix = "[" + project.getProjectKey() + "] ";
        String summary = entry.itemKey() != null
                ? prefix + entry.itemKey() + " " + entry.title()
                : prefix + entry.title();
        appendLine(sb, "SUMMARY:" + escapeText(summary));

        String lang = (langOverride != null && !langOverride.isBlank())
                ? langOverride.trim().toLowerCase()
                : LocaleContextHolder.getLocale().getLanguage();
        boolean isEn = lang.startsWith("en");
        boolean isFr = lang.startsWith("fr");

        StringBuilder desc = new StringBuilder();
        desc.append(isEn ? "Project: " : isFr ? "Projet : " : "Proyecto: ").append(project.getName());
        if ("EVENT".equals(entry.kind()) && entry.eventType() != null) {
            desc.append(isEn ? "\nType: " : isFr ? "\nType : " : "\nTipo: ").append(entry.eventType());
        } else if (entry.itemStatus() != null) {
            desc.append(isEn ? "\nStatus: " : isFr ? "\nStatut : " : "\nEstado: ").append(entry.itemStatus());
        }
        if (Boolean.TRUE.equals(entry.isBlocked())) {
            desc.append(isEn ? "\nBLOCKED" : isFr ? "\nBLOQUÉE" : "\nBLOQUEADA");
            if (entry.blockReason() != null && !entry.blockReason().isBlank()) {
                desc.append(": ").append(entry.blockReason());
            }
        }
        appendLine(sb, "DESCRIPTION:" + escapeText(desc.toString()));
        appendLine(sb, "END:VEVENT");
    }

    private void appendLine(StringBuilder sb, String line) {
        sb.append(line).append("\r\n");
    }

    private String escapeText(String raw) {
        if (raw == null) {
            return "";
        }
        return raw
                .replace("\\", "\\\\")
                .replace(";", "\\;")
                .replace(",", "\\,")
                .replace("\r\n", "\\n")
                .replace("\n", "\\n")
                .replace("\r", "\\n");
    }

    private String generateToken() {
        byte[] bytes = new byte[24];
        SECURE_RANDOM.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    private CalendarFeedTokenResponse toResponse(String token) {
        return new CalendarFeedTokenResponse(token, "/api/calendar/ical/" + token + ".ics");
    }
}
