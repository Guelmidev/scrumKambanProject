package com.agileorganizer.team.dto;

import com.agileorganizer.team.TeamMember;
import com.agileorganizer.team.TeamRole;

import java.time.Instant;
import java.util.UUID;

public record TeamMemberResponse(
        UUID userId,
        String name,
        String email,
        String avatarUrl,
        String githubUsername,
        TeamRole role,
        Instant joinedAt
) {
    public static TeamMemberResponse from(TeamMember member) {
        return new TeamMemberResponse(
                member.getUser().getId(),
                member.getUser().getName(),
                member.getUser().getEmail(),
                member.getUser().getAvatarUrl(),
                member.getUser().getGithubUsername(),
                member.getRole(),
                member.getJoinedAt()
        );
    }
}
