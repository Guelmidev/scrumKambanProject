package com.agileorganizer.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

public record LoginRequest(
        @NotBlank(message = "El email es obligatorio.")
        @Email(message = "El formato de email no es válido.")
        String email,
        @NotBlank(message = "La contraseña es obligatoria.")
        String password
) {
}
