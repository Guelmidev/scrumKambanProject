package com.agileorganizer.audit.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record DailyStandupResponse(
        UUID projectId,
        String projectName,
        String scope,
        String authorName,
        Instant generatedAt,
        List<StandupItemSummary> yesterday,
        List<StandupItemSummary> today,
        List<StandupItemSummary> blockers,
        String markdown
) {
    public record StandupItemSummary(
            UUID id,
            String itemKey,
            String title,
            String status,
            String assigneeName,
            String blockReason
    ) {
    }
}
