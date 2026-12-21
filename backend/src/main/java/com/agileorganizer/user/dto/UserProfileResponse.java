package com.agileorganizer.user.dto;

import com.agileorganizer.user.AuthProvider;
import com.agileorganizer.user.ThemePreference;
import com.agileorganizer.user.User;

import java.util.UUID;

public record UserProfileResponse(
        UUID id,
        String name,
        String email,
        AuthProvider authProvider,
        String githubUsername,
        String avatarUrl,
        ThemePreference themePreference
) {
    public static UserProfileResponse from(User user) {
        return new UserProfileResponse(
                user.getId(),
                user.getName(),
                user.getEmail(),
                user.getAuthProvider(),
                user.getGithubUsername(),
                user.getAvatarUrl(),
                user.getThemePreference()
        );
    }
}
