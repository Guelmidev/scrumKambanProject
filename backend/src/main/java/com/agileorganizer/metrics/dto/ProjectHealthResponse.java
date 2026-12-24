package com.agileorganizer.metrics.dto;

import java.util.List;
import java.util.UUID;

public record ProjectHealthResponse(
        UUID projectId,
        String status,
        int score,
        int agingWipCount,
        int blockedCount,
        int scopeCreepPoints,
        String activeSprintName,
        List<HealthSignal> signals,
        List<AgingItemSummary> agingItems
) {
}
