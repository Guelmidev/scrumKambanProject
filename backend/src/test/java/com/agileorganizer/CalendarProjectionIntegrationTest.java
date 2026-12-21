package com.agileorganizer;

import com.agileorganizer.calendar.CalendarService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class CalendarProjectionIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void ca08_calendarExpandsWeekdayDailyAndProjectsScheduledAndSprintTasksWithColors() throws Exception {
        Fixture f = setupProject();

        // Create sprint Mon 2026-12-07 .. Sun 2026-12-13 (5 weekdays: Mon..Fri)
        MvcResult sprintRes = mockMvc.perform(post("/api/projects/{id}/sprints", f.projectId)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Sprint Calendario",
                                "goal", "Probar calendario automático UTC",
                                "startDate", "2026-12-07",
                                "endDate", "2026-12-13"
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        String sprintId = objectMapper.readTree(sprintRes.getResponse().getContentAsString()).get("id").asText();

        // Scheduled task (STORY -> blue)
        mockMvc.perform(post("/api/projects/{id}/items", f.projectId)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", "Historia programada",
                                "type", "STORY",
                                "status", "TODO",
                                "sprintId", sprintId,
                                "storyPoints", 3,
                                "scheduledStart", "2026-12-08T09:00:00Z",
                                "scheduledEnd", "2026-12-08T12:00:00Z"
                        ))))
                .andExpect(status().isCreated());

        // Unscheduled active-sprint task (BUG -> amber, allDay = true over sprint range)
        mockMvc.perform(post("/api/projects/{id}/items", f.projectId)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", "Bug sin fecha",
                                "type", "BUG",
                                "status", "IN_PROGRESS",
                                "sprintId", sprintId,
                                "storyPoints", 2
                        ))))
                .andExpect(status().isCreated());

        // Start sprint (generates DAILY WEEKDAYS 10:00 UTC + PLANNING + REVIEW + RETRO)
        mockMvc.perform(post("/api/sprints/{id}/start", sprintId).cookie(f.ownerCookie))
                .andExpect(status().isOk());

        // Query full week UTC (Mon 2026-12-07 to Sun 2026-12-13)
        MvcResult calRes = mockMvc.perform(get("/api/projects/{id}/calendar", f.projectId)
                        .cookie(f.ownerCookie)
                        .param("from", "2026-12-07T00:00:00Z")
                        .param("to", "2026-12-13T23:59:59Z"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode items = objectMapper.readTree(calRes.getResponse().getContentAsString()).get("items");
        List<String> dailyStarts = new ArrayList<>();
        JsonNode scheduledTask = null;
        JsonNode allDayBug = null;

        for (JsonNode entry : items) {
            if ("EVENT".equals(entry.get("kind").asText()) && "DAILY".equals(entry.get("eventType").asText())) {
                dailyStarts.add(entry.get("startAt").asText());
                assertThat(entry.get("color").asText()).isEqualTo(CalendarService.EVENT_COLOR);
            }
            if ("TASK".equals(entry.get("kind").asText()) && "Historia programada".equals(entry.get("title").asText())) {
                scheduledTask = entry;
            }
            if ("TASK".equals(entry.get("kind").asText()) && "Bug sin fecha".equals(entry.get("title").asText())) {
                allDayBug = entry;
            }
        }

        // Exact 5 weekday Daily occurrences at 10:00:00Z (no Sat/Sun!)
        assertThat(dailyStarts).containsExactly(
                "2026-12-07T10:00:00Z",
                "2026-12-08T10:00:00Z",
                "2026-12-09T10:00:00Z",
                "2026-12-10T10:00:00Z",
                "2026-12-11T10:00:00Z"
        );
        assertThat(scheduledTask).isNotNull();
        assertThat(scheduledTask.get("allDay").asBoolean()).isFalse();
        assertThat(scheduledTask.get("color").asText()).isEqualTo(CalendarService.COLOR_STORY);
        assertThat(scheduledTask.get("startAt").asText()).isEqualTo("2026-12-08T09:00:00Z");

        assertThat(allDayBug).isNotNull();
        assertThat(allDayBug.get("allDay").asBoolean()).isTrue();
        assertThat(allDayBug.get("color").asText()).isEqualTo(CalendarService.COLOR_BUG);
        assertThat(allDayBug.get("startAt").asText()).isEqualTo("2026-12-07T00:00:00Z");
    }

    @Test
    void recurrenceRulesAndEventCrudWorkInUtc() throws Exception {
        Fixture f = setupProject();

        // Create WEEKLY event limited by recurrenceUntil
        MvcResult createRes = mockMvc.perform(post("/api/projects/{id}/events", f.projectId)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", "Sync Semanal",
                                "type", "CUSTOM",
                                "startAt", "2026-12-01T14:00:00Z",
                                "endAt", "2026-12-01T14:30:00Z",
                                "recurrenceRule", "WEEKLY",
                                "recurrenceUntil", "2026-12-16"
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        String eventId = objectMapper.readTree(createRes.getResponse().getContentAsString()).get("id").asText();

        MvcResult calRes = mockMvc.perform(get("/api/projects/{id}/calendar", f.projectId)
                        .cookie(f.ownerCookie)
                        .param("from", "2026-12-01T00:00:00Z")
                        .param("to", "2026-12-31T23:59:59Z"))
                .andExpect(status().isOk())
                .andReturn();

        List<String> occs = new ArrayList<>();
        for (JsonNode n : objectMapper.readTree(calRes.getResponse().getContentAsString()).get("items")) {
            occs.add(n.get("startAt").asText());
        }
        assertThat(occs).containsExactly(
                "2026-12-01T14:00:00Z",
                "2026-12-08T14:00:00Z",
                "2026-12-15T14:00:00Z"
        );

        // PATCH to DAILY
        mockMvc.perform(patch("/api/events/{id}", eventId)
                        .cookie(f.ownerCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", "Sync Diario",
                                "recurrenceRule", "DAILY",
                                "recurrenceUntil", "2026-12-04"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Sync Diario"));

        mockMvc.perform(get("/api/projects/{id}/calendar", f.projectId)
                        .cookie(f.ownerCookie)
                        .param("from", "2026-12-01T00:00:00Z")
                        .param("to", "2026-12-10T23:59:59Z"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(4));

        // DELETE event
        mockMvc.perform(delete("/api/events/{id}", eventId).cookie(f.ownerCookie))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/projects/{id}/calendar", f.projectId)
                        .cookie(f.ownerCookie)
                        .param("from", "2026-12-01T00:00:00Z")
                        .param("to", "2026-12-10T23:59:59Z"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0));
    }

    private Fixture setupProject() throws Exception {
        MvcResult authRes = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Cal Owner",
                                "email", "cal-" + UUID.randomUUID() + "@example.com",
                                "password", "password123"
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        Cookie cookie = authRes.getResponse().getCookie("ao_session");

        MvcResult teamRes = mockMvc.perform(post("/api/teams")
                        .cookie(cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("name", "Cal Team"))))
                .andExpect(status().isCreated())
                .andReturn();
        String teamId = objectMapper.readTree(teamRes.getResponse().getContentAsString()).get("id").asText();

        MvcResult projRes = mockMvc.perform(post("/api/teams/{id}/projects", teamId)
                        .cookie(cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Cal Project",
                                "projectKey", "CAL",
                                "methodology", "SCRUM",
                                "useBasicTemplate", false
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        String projectId = objectMapper.readTree(projRes.getResponse().getContentAsString()).get("id").asText();

        return new Fixture(cookie, projectId);
    }

    private record Fixture(Cookie ownerCookie, String projectId) {
    }
}
