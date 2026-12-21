package com.agileorganizer.item.dto;

import com.agileorganizer.item.ChecklistItem;

import java.util.UUID;

public record ChecklistItemResponse(
        UUID id,
        UUID itemId,
        String text,
        Boolean isCompleted,
        Integer position
) {
    public static ChecklistItemResponse from(ChecklistItem item) {
        return new ChecklistItemResponse(
                item.getId(),
                item.getItem().getId(),
                item.getText(),
                item.getIsCompleted(),
                item.getPosition()
        );
    }
}
