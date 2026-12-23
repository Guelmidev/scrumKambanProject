package com.agileorganizer.github.dto;

import com.agileorganizer.github.CommitLinkStatus;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record GitHubDryRunResponse(
        String commitMessage,
        CommitLinkStatus decision,
        boolean explicitKeyMatch,
        MatchCandidate bestMatch,
        List<MatchCandidate> candidates
) {
    public record MatchCandidate(
            UUID itemId,
            String itemKey,
            String title,
            String status,
            BigDecimal score,
            int keywordMatches
    ) {
    }
}
