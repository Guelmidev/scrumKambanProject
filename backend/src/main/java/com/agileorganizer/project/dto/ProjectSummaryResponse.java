package com.agileorganizer.project.dto;

import com.agileorganizer.project.ApprovalMode;
import com.agileorganizer.project.Methodology;
import com.agileorganizer.project.Project;

import java.time.Instant;
import java.util.UUID;

public record ProjectSummaryResponse(
        UUID id,
        UUID teamId,
        String name,
        String projectKey,
        Methodology methodology,
        ApprovalMode approvalMode,
        Integer wipInProgressLimit,
        Integer wipReviewLimit,
        Boolean simpleUseInReview,
        String logoUrl,
        String bannerUrl,
        Instant createdAt
) {
    public static ProjectSummaryResponse from(Project project) {
        return new ProjectSummaryResponse(
                project.getId(),
                project.getTeam().getId(),
                project.getName(),
                project.getProjectKey(),
                project.getMethodology(),
                project.getApprovalMode(),
                project.getWipInProgressLimit(),
                project.getWipReviewLimit(),
                project.getSimpleUseInReview(),
                project.getLogoUrl(),
                project.getBannerUrl(),
                project.getCreatedAt()
        );
    }
}
