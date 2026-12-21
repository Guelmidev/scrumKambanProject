package com.agileorganizer.metrics.dto;

import java.util.List;
import java.util.UUID;

public record FlowMetricsResponse(
        UUID projectId,
        double leadTimeHours,
        double cycleTimeHours,
        long completedCount,
        List<WeeklyThroughput> throughputByWeek
) {
}
