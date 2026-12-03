package com.autodev.auth.dto;

import com.autodev.auth.model.Role;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;

public final class AuthDtos {

    private AuthDtos() {
    }

    public record LoginRequest(
            @NotBlank String username,
            @NotBlank String password
    ) {
    }

    public record RegisterRequest(
            @NotBlank @Size(min = 3, max = 80) String username,
            @NotBlank @Email String email,
            @NotBlank @Size(min = 6, max = 128) String password,
            Role role
    ) {
    }

    public record AuthResponse(
            String token,
            String tokenType,
            long expiresInSeconds,
            UserSummary user
    ) {
    }

    public record UserSummary(
            Long id,
            String username,
            String email,
            Role role,
            boolean enabled,
            Instant createdAt
    ) {
    }

    public record RoleUpdateRequest(
            @NotNull Role role
    ) {
    }
}
