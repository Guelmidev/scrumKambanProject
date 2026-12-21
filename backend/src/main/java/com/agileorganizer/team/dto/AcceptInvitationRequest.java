package com.agileorganizer.team.dto;

import java.util.UUID;

public record AcceptInvitationRequest(
        String code,
        UUID invitationId
) {
}
