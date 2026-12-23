package com.agileorganizer.project.dto;

import com.agileorganizer.project.ApprovalMode;
import com.agileorganizer.project.Methodology;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

public record UpdateProjectSettingsRequest(
        Methodology methodology,
        @Min(value = 1, message = "wipInProgressLimit debe ser al menos 1.")
        Integer wipInProgressLimit,
        @Min(value = 1, message = "wipReviewLimit debe ser al menos 1.")
        Integer wipReviewLimit,
        Boolean autoMoveToReviewOnPush,
        Boolean simpleUseInReview,
        ApprovalMode approvalMode,
        @Size(max = 255)
        String githubRepoUrl,
        @Size(max = 255)
        String githubWebhookSecret,
        @Size(max = 1000)
        String chatWebhookUrl
) {
}
