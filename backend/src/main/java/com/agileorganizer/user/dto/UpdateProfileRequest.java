package com.agileorganizer.user.dto;

import com.agileorganizer.user.ThemePreference;
import jakarta.validation.constraints.Size;

public record UpdateProfileRequest(
        @Size(min = 1, max = 120, message = "El nombre debe tener entre 1 y 120 caracteres.")
        String name,
        @Size(max = 100, message = "El usuario de GitHub no puede superar los 100 caracteres.")
        String githubUsername,
        ThemePreference themePreference
) {
}
