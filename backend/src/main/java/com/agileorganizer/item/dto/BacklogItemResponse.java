package com.agileorganizer.item.dto;

import com.agileorganizer.github.dto.GitHubCommitLinkResponse;
import com.agileorganizer.item.BacklogItem;
import com.agileorganizer.item.ItemStatus;
import com.agileorganizer.item.ItemType;
import com.agileorganizer.item.Priority;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record BacklogItemResponse(
        UUID id,
        UUID projectId,
        UUID sprintId,
        String itemKey,
        String title,
        String description,
        ItemType type,
        ItemStatus status,
        Integer storyPoints,
        List<String> keywords,
        Priority priority,
        UUID assigneeId,
        String assigneeName,
        Integer position,
        Boolean isBlocked,
        String blockReason,
        Boolean addedAfterSprintStart,
        Instant scheduledStart,
        Instant scheduledEnd,
        Instant createdAt,
        Instant startedAt,
        Instant completedAt,
        Integer version,
        long checklistTotal,
        long checklistCompleted,
        List<ChecklistItemResponse> checklist,
        List<CommentResponse> comments,
        String latestCommitUrl,
        boolean hasSuggestedCommits,
        List<GitHubCommitLinkResponse> commitLinks
) {
    public static BacklogItemResponse from(BacklogItem item,
                                           long checklistTotal,
                                           long checklistCompleted,
                                           List<ChecklistItemResponse> checklist,
                                           List<CommentResponse> comments) {
        return from(item, checklistTotal, checklistCompleted, checklist, comments, null, false, List.of());
    }

    public static BacklogItemResponse from(BacklogItem item,
                                           long checklistTotal,
                                           long checklistCompleted,
                                           List<ChecklistItemResponse> checklist,
                                           List<CommentResponse> comments,
                                           String latestCommitUrl,
                                           boolean hasSuggestedCommits,
                                           List<GitHubCommitLinkResponse> commitLinks) {
        return new BacklogItemResponse(
                item.getId(),
                item.getProject().getId(),
                item.getSprintId(),
                item.getItemKey(),
                item.getTitle(),
                item.getDescription(),
                item.getType(),
                item.getStatus(),
                item.getStoryPoints(),
                item.getKeywords() != null ? List.copyOf(item.getKeywords()) : List.of(),
                item.getPriority(),
                item.getAssignee() != null ? item.getAssignee().getId() : null,
                item.getAssignee() != null ? item.getAssignee().getName() : null,
                item.getPosition(),
                item.getIsBlocked(),
                item.getBlockReason(),
                item.getAddedAfterSprintStart(),
                item.getScheduledStart(),
                item.getScheduledEnd(),
                item.getCreatedAt(),
                item.getStartedAt(),
                item.getCompletedAt(),
                item.getVersion(),
                checklistTotal,
                checklistCompleted,
                checklist,
                comments,
                latestCommitUrl,
                hasSuggestedCommits,
                commitLinks != null ? commitLinks : List.of()
        );
    }
}
