package com.agileorganizer.metrics.dto;

import com.agileorganizer.item.ItemStatus;

import java.util.UUID;

public record AgingItemSummary(
        UUID itemId,
        String itemKey,
        String title,
        ItemStatus status,
        String assigneeName,
        long ageDays
) {
}
