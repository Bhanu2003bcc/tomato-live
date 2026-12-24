package com.tomatolive.common.security;

import com.tomatolive.common.error.ApiException;
import com.tomatolive.common.error.ErrorCode;
import com.tomatolive.user.Role;
import java.util.UUID;
import org.springframework.security.oauth2.jwt.Jwt;

/** The verified caller. Services use it to check ownership, not only the role. */
public record CurrentUser(UUID id, Role role) {

    public static final String ROLE_CLAIM = "role";

    public static CurrentUser from(Jwt jwt) {
        return new CurrentUser(UUID.fromString(jwt.getSubject()), Role.valueOf(jwt.getClaimAsString(ROLE_CLAIM)));
    }

    /** Requires the caller to be this exact restaurant, rider or customer. */
    public void requireSelf(Role expectedRole, UUID expectedId) {
        if (role != expectedRole || !id.equals(expectedId)) {
            throw new ApiException(ErrorCode.FORBIDDEN, "You do not have access to this resource");
        }
    }
}
