package com.agileorganizer.sprint.dto;

import com.agileorganizer.sprint.Sprint;
import com.agileorganizer.sprint.SprintStatus;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record SprintResponse(
        UUID id,
        UUID projectId,
        String name,
        String goal,
        LocalDate startDate,
        LocalDate endDate,
        SprintStatus status,
        Integer initialCommittedPoints,
        Instant startedAt,
        Instant closedAt
) {
    public static SprintResponse from(Sprint s) {
        return new SprintResponse(
                s.getId(),
                s.getProject().getId(),
                s.getName(),
                s.getGoal(),
                s.getStartDate(),
                s.getEndDate(),
                s.getStatus(),
                s.getInitialCommittedPoints(),
                s.getStartedAt(),
                s.getClosedAt()
        );
    }
}
