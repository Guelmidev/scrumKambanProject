package com.agileorganizer.team.dto;

import com.agileorganizer.team.InvitationType;
import com.agileorganizer.team.TeamRole;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;

public record CreateInvitationRequest(
        @NotNull(message = "El tipo de invitación es obligatorio.")
        InvitationType type,
        @NotNull(message = "El rol es obligatorio.")
        TeamRole role,
        @Email(message = "El email de destino no es válido.")
        String targetEmail,
        Instant expiresAt,
        @Min(value = 1, message = "maxUses debe ser al menos 1.")
        Integer maxUses
) {
}
