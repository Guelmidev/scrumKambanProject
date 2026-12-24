package com.agileorganizer.user.dto;

import com.agileorganizer.item.ItemStatus;
import com.agileorganizer.item.ItemType;
import com.agileorganizer.item.Priority;

import java.time.Instant;
import java.util.UUID;

public record MyWorkItemSummary(
        UUID id,
        UUID projectId,
        String projectName,
        String projectKey,
        UUID teamId,
        String teamName,
        String itemKey,
        String title,
        ItemType type,
        ItemStatus status,
        Priority priority,
        Integer storyPoints,
        boolean isBlocked,
        String blockReason,
        Instant scheduledEnd,
        Instant statusChangedAt,
        String assigneeName,
        long blockingCount
) {
}
