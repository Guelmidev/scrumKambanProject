package com.agileorganizer.metrics.dto;

import java.util.List;
import java.util.UUID;

public record SprintMetricsResponse(
        UUID sprintId,
        int initialCommittedPoints,
        int velocity,
        double averageVelocity,
        double scopeCreepPercent,
        List<BurndownPoint> burndownIdeal,
        List<BurndownPoint> burndownReal
) {
}
