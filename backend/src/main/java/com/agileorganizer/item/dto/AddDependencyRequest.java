package com.agileorganizer.item.dto;

import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record AddDependencyRequest(@NotNull UUID dependsOnItemId) {
}
