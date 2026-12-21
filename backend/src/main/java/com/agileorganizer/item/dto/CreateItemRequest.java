package com.agileorganizer.item.dto;

import com.agileorganizer.item.ItemStatus;
import com.agileorganizer.item.ItemType;
import com.agileorganizer.item.Priority;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record CreateItemRequest(
        @NotBlank(message = "El título es obligatorio.")
        @Size(max = 200, message = "El título no puede superar los 200 caracteres.")
        String title,
        String description,
        ItemType type,
        ItemStatus status,
        Priority priority,
        Integer storyPoints,
        List<String> keywords,
        UUID assigneeId,
        UUID sprintId,
        Integer position,
        Instant scheduledStart,
        Instant scheduledEnd
) {
}
