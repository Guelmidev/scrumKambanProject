package com.agileorganizer.team.dto;

import com.agileorganizer.team.InvitationStatus;
import com.agileorganizer.team.InvitationType;
import com.agileorganizer.team.TeamInvitation;
import com.agileorganizer.team.TeamRole;

import java.time.Instant;
import java.util.UUID;

public record InvitationResponse(
        UUID id,
        UUID teamId,
        InvitationType type,
        String code,
        String targetEmail,
        TeamRole role,
        Instant expiresAt,
        Integer maxUses,
        Integer usedCount,
        InvitationStatus status
) {
    public static InvitationResponse from(TeamInvitation invitation) {
        return new InvitationResponse(
                invitation.getId(),
                invitation.getTeam().getId(),
                invitation.getType(),
                invitation.getCode(),
                invitation.getTargetEmail(),
                invitation.getRole(),
                invitation.getExpiresAt(),
                invitation.getMaxUses(),
                invitation.getUsedCount(),
                invitation.getStatus()
        );
    }
}
