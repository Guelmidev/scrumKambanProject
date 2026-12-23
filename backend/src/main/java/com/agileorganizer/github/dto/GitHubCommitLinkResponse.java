package com.agileorganizer.github.dto;

import com.agileorganizer.github.CommitLinkStatus;
import com.agileorganizer.github.GitHubCommitLink;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record GitHubCommitLinkResponse(
        UUID id,
        UUID itemId,
        String deliveryId,
        String commitSha,
        String commitMessage,
        String branch,
        String authorUsername,
        String authorEmail,
        String commitUrl,
        String compareUrl,
        String effectiveUrl,
        BigDecimal matchScore,
        CommitLinkStatus status,
        Integer filesChanged,
        Integer additions,
        Integer deletions,
        Instant createdAt
) {
    public static GitHubCommitLinkResponse from(GitHubCommitLink link) {
        return new GitHubCommitLinkResponse(
                link.getId(),
                link.getItem().getId(),
                link.getDeliveryId(),
                link.getCommitSha(),
                link.getCommitMessage(),
                link.getBranch(),
                link.getAuthorUsername(),
                link.getAuthorEmail(),
                link.getCommitUrl(),
                link.getCompareUrl(),
                link.getEffectiveUrl(),
                link.getMatchScore(),
                link.getStatus(),
                link.getFilesChanged(),
                link.getAdditions(),
                link.getDeletions(),
                link.getCreatedAt()
        );
    }
}
