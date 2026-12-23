package com.agileorganizer.github.dto;

import jakarta.validation.constraints.NotBlank;

import java.util.UUID;

public record GitHubDryRunRequest(
        @NotBlank(message = "El mensaje de commit es obligatorio.")
        String commitMessage,
        UUID authorId
) {
}
