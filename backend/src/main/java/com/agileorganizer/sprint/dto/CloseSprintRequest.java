package com.agileorganizer.sprint.dto;

import com.agileorganizer.sprint.CarryOverTarget;

import java.util.UUID;

public record CloseSprintRequest(
        CarryOverTarget carryOverTarget,
        UUID nextSprintId
) {
}
