package com.agileorganizer.item.dto;

import com.agileorganizer.github.dto.GitHubCommitLinkResponse;
import com.agileorganizer.item.BacklogItem;
import com.agileorganizer.item.ItemStatus;
import com.agileorganizer.item.ItemType;
import com.agileorganizer.item.Priority;
import com.agileorganizer.media.dto.AttachmentResponse;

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
        Instant statusChangedAt,
        Integer version,
        long checklistTotal,
        long checklistCompleted,
        List<ChecklistItemResponse> checklist,
        List<CommentResponse> comments,
        String latestCommitUrl,
        boolean hasSuggestedCommits,
        UUID latestSuggestedCommitLinkId,
        List<GitHubCommitLinkResponse> commitLinks,
        UUID coverAttachmentId,
        String coverUrl,
        long attachmentCount,
        List<AttachmentResponse> attachments,
        List<ItemDependencySummary> blockedBy,
        List<ItemDependencySummary> blocks,
        long openBlockerCount
) {
    public static BacklogItemResponse from(BacklogItem item,
                                           long checklistTotal,
                                           long checklistCompleted,
                                           List<ChecklistItemResponse> checklist,
                                           List<CommentResponse> comments) {
        return from(item, checklistTotal, checklistCompleted, checklist, comments, null, false, null, List.of(), 0, List.of());
    }

    public static BacklogItemResponse from(BacklogItem item,
                                           long checklistTotal,
                                           long checklistCompleted,
                                           List<ChecklistItemResponse> checklist,
                                           List<CommentResponse> comments,
                                           String latestCommitUrl,
                                           boolean hasSuggestedCommits,
                                           List<GitHubCommitLinkResponse> commitLinks) {
        return from(item, checklistTotal, checklistCompleted, checklist, comments, latestCommitUrl, hasSuggestedCommits, null, commitLinks, 0, List.of());
    }

    public static BacklogItemResponse from(BacklogItem item,
                                           long checklistTotal,
                                           long checklistCompleted,
                                           List<ChecklistItemResponse> checklist,
                                           List<CommentResponse> comments,
                                           String latestCommitUrl,
                                           boolean hasSuggestedCommits,
                                           UUID latestSuggestedCommitLinkId,
                                           List<GitHubCommitLinkResponse> commitLinks,
                                           long attachmentCount,
                                           List<AttachmentResponse> attachments) {
        return from(
                item, checklistTotal, checklistCompleted, checklist, comments,
                latestCommitUrl, hasSuggestedCommits, latestSuggestedCommitLinkId,
                commitLinks, attachmentCount, attachments,
                List.of(), List.of(), 0L
        );
    }

    public static BacklogItemResponse from(BacklogItem item,
                                           long checklistTotal,
                                           long checklistCompleted,
                                           List<ChecklistItemResponse> checklist,
                                           List<CommentResponse> comments,
                                           String latestCommitUrl,
                                           boolean hasSuggestedCommits,
                                           UUID latestSuggestedCommitLinkId,
                                           List<GitHubCommitLinkResponse> commitLinks,
                                           long attachmentCount,
                                           List<AttachmentResponse> attachments,
                                           List<ItemDependencySummary> blockedBy,
                                           List<ItemDependencySummary> blocks,
                                           long openBlockerCount) {
        UUID coverId = item.getCoverAttachmentId();
        String coverUrl = coverId != null ? "/api/attachments/" + coverId + "/download" : null;
        Instant statusChangedAt = item.getStatusChangedAt() != null
                ? item.getStatusChangedAt()
                : (item.getStartedAt() != null ? item.getStartedAt() : item.getCreatedAt());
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
                statusChangedAt,
                item.getVersion(),
                checklistTotal,
                checklistCompleted,
                checklist,
                comments,
                latestCommitUrl,
                hasSuggestedCommits,
                latestSuggestedCommitLinkId,
                commitLinks != null ? commitLinks : List.of(),
                coverId,
                coverUrl,
                attachmentCount,
                attachments != null ? attachments : List.of(),
                blockedBy != null ? blockedBy : List.of(),
                blocks != null ? blocks : List.of(),
                openBlockerCount
        );
    }
}
