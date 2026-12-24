package com.agileorganizer.user.dto;

import java.util.List;

public record MyWorkResponse(
        List<MyWorkItemSummary> overdueAndDueToday,
        List<MyWorkItemSummary> inProgress,
        List<MyWorkItemSummary> awaitingMyReview,
        List<MyWorkItemSummary> blockingOthers,
        List<MyWorkItemSummary> assignedUpNext,
        long unreadNotificationsCount
) {
}
