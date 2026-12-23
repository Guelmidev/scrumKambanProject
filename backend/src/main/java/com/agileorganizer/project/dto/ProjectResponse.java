package com.agileorganizer.project.dto;

import com.agileorganizer.project.ApprovalMode;
import com.agileorganizer.project.Methodology;
import com.agileorganizer.project.Project;
import com.agileorganizer.team.TeamRole;

import java.time.Instant;
import java.util.UUID;

public record ProjectResponse(
        UUID id,
        UUID teamId,
        String name,
        String projectKey,
        Methodology methodology,
        Integer wipInProgressLimit,
        Integer wipReviewLimit,
        Boolean autoMoveToReviewOnPush,
        Boolean simpleUseInReview,
        ApprovalMode approvalMode,
        String githubRepoUrl,
        boolean githubWebhookConfigured,
        String chatWebhookUrl,
        String logoUrl,
        String bannerUrl,
        TeamRole myRole,
        String invitationCode,
        Instant createdAt
) {
    public static ProjectResponse from(Project project, TeamRole myRole, String invitationCode) {
        return new ProjectResponse(
                project.getId(),
                project.getTeam().getId(),
                project.getName(),
                project.getProjectKey(),
                project.getMethodology(),
                project.getWipInProgressLimit(),
                project.getWipReviewLimit(),
                project.getAutoMoveToReviewOnPush(),
                project.getSimpleUseInReview(),
                project.getApprovalMode(),
                project.getGithubRepoUrl(),
                project.getGithubWebhookSecret() != null && !project.getGithubWebhookSecret().isBlank(),
                project.getChatWebhookUrl(),
                project.getLogoUrl(),
                project.getBannerUrl(),
                myRole,
                invitationCode,
                project.getCreatedAt()
        );
    }
}
