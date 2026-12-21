package com.agileorganizer.item.dto;

import com.agileorganizer.item.ItemStatus;
import jakarta.validation.constraints.NotNull;

public record TransitionItemRequest(
        @NotNull(message = "targetStatus es obligatorio.")
        ItemStatus targetStatus,
        Integer version
) {
}
