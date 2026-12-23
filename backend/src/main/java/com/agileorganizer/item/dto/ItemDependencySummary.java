package com.agileorganizer.item.dto;

import com.agileorganizer.item.BacklogItem;
import com.agileorganizer.item.ItemStatus;

import java.util.UUID;

public record ItemDependencySummary(
        UUID id,
        String itemKey,
        String title,
        ItemStatus status
) {
    public static ItemDependencySummary from(BacklogItem item) {
        return new ItemDependencySummary(
                item.getId(),
                item.getItemKey(),
                item.getTitle(),
                item.getStatus()
        );
    }
}
