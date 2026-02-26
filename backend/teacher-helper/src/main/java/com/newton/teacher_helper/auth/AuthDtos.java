package com.newton.teacher_helper.auth;

import com.newton.teacher_helper.user.RoleName;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.Set;

public class AuthDtos {

    public record LoginRequest(
            @Email @NotBlank String email,
            @NotBlank String password
    ) {
    }

    public record LoginResponse(
            String token,
            UserResponse user
    ) {
    }

    public record RegisterUserRequest(
            @Email @NotBlank String email,
            @NotBlank @Size(min = 8, max = 255) String password,
            @NotBlank String fullName,
            String schoolId,
            Set<RoleName> roles
    ) {
    }

    public record UserResponse(
            Long id,
            String email,
            String fullName,
            String schoolId,
            boolean enabled,
            Set<RoleName> roles
    ) {
    }
}

