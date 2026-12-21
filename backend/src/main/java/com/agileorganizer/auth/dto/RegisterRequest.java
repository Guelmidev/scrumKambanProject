package com.agileorganizer.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RegisterRequest(
        @NotBlank(message = "El nombre es obligatorio.")
        @Size(max = 120, message = "El nombre no puede superar los 120 caracteres.")
        String name,
        @NotBlank(message = "El email es obligatorio.")
        @Email(message = "El formato de email no es válido.")
        @Size(max = 255)
        String email,
        @NotBlank(message = "La contraseña es obligatoria.")
        @Size(min = 6, max = 100, message = "La contraseña debe tener al menos 6 caracteres.")
        String password
) {
}
