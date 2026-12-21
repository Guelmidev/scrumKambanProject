package com.agileorganizer.team.dto;

import com.agileorganizer.team.TeamRole;
import jakarta.validation.constraints.NotNull;

public record UpdateMemberRoleRequest(
        @NotNull(message = "El nuevo rol es obligatorio.")
        TeamRole role
) {
}
