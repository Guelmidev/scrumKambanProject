package com.agileorganizer.project.dto;

import com.agileorganizer.item.dto.BacklogItemResponse;

import java.util.List;

public record ImportItemsResponse(
        int importedCount,
        List<BacklogItemResponse> items
) {
}
