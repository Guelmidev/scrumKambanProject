package com.agileorganizer.security;

import java.util.UUID;

public record AuthenticatedUser(UUID id, String email) {
}
