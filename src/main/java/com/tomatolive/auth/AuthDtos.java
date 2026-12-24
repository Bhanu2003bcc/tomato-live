package com.tomatolive.auth;

import com.tomatolive.common.geo.GeoPoint;
import com.tomatolive.user.Role;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

final class AuthDtos {

    private AuthDtos() {
    }

    record RegisterRequest(
            @NotBlank @Email @Size(max = 254) String email,
            @NotNull @Size(min = 8, max = 72) String password,
            @NotBlank @Size(max = 100) String name,
            @Schema(description = "CUSTOMER, RESTAURANT or RIDER. ADMIN is refused.") @NotNull Role role,
            @Schema(description = "Required for RESTAURANT, ignored otherwise") @Valid GeoPoint location) {

        @Override
        public String toString() {
            return "RegisterRequest[role=" + role + "]";
        }
    }

    record LoginRequest(@NotBlank @Size(max = 254) String email, @NotNull @Size(max = 72) String password) {

        @Override
        public String toString() {
            return "LoginRequest[]";
        }
    }

    record TokenResponse(UUID id, Role role, String token) {
    }
}
