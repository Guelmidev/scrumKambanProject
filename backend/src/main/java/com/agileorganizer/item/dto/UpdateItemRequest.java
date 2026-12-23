package com.agileorganizer.item.dto;

import com.agileorganizer.item.ItemType;
import com.agileorganizer.item.Priority;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record UpdateItemRequest(
        @Size(min = 1, max = 200, message = "El título debe tener entre 1 y 200 caracteres.")
        String title,
        String description,
        ItemType type,
        Priority priority,
        Integer storyPoints,
        List<String> keywords,
        UUID assigneeId,
        Boolean unassign,
        Boolean isBlocked,
        @Size(max = 255, message = "El motivo de bloqueo no puede superar los 255 caracteres.")
        String blockReason,
        Instant scheduledStart,
        Instant scheduledEnd,
        UUID sprintId,
        Boolean unassignSprint,
        Integer position,
        Integer version
) {
}
