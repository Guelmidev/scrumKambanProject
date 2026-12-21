package com.agileorganizer.team.dto;

import com.agileorganizer.project.dto.ProjectSummaryResponse;
import com.agileorganizer.team.TeamRole;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record TeamResponse(
        UUID id,
        String name,
        String slug,
        TeamRole myRole,
        Instant createdAt,
        List<ProjectSummaryResponse> projects,
        List<TeamMemberResponse> members,
        List<InvitationResponse> activeInvitations
) {
}
