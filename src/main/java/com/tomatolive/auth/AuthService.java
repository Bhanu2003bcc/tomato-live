package com.tomatolive.auth;

import com.tomatolive.auth.AuthDtos.LoginRequest;
import com.tomatolive.auth.AuthDtos.RegisterRequest;
import com.tomatolive.auth.AuthDtos.TokenResponse;
import com.tomatolive.common.error.ApiException;
import com.tomatolive.common.error.ErrorCode;
import com.tomatolive.restaurant.RestaurantService;
import com.tomatolive.rider.RiderService;
import com.tomatolive.user.Role;
import com.tomatolive.user.User;
import com.tomatolive.user.UserService;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Optional;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
class AuthService {

    private static final int BCRYPT_MAX_BYTES = 72;

    private final UserService users;
    private final RestaurantService restaurants;
    private final RiderService riders;
    private final PasswordEncoder passwords;
    private final TokenService tokens;
    private final TransactionTemplate transactions;
    private final LoginAttempts attempts;
    private final String dummyHash;

    AuthService(UserService users, RestaurantService restaurants, RiderService riders,
            PasswordEncoder passwords, TokenService tokens, TransactionTemplate transactions,
            LoginAttempts attempts) {
        this.users = users;
        this.restaurants = restaurants;
        this.riders = riders;
        this.passwords = passwords;
        this.tokens = tokens;
        this.transactions = transactions;
        this.attempts = attempts;
        this.dummyHash = passwords.encode("unused");
    }

    // Neither method is transactional as a whole: hashing a password is slow and must not hold a
    // database connection.
    TokenResponse register(RegisterRequest request) {
        if (request.role() == Role.ADMIN) {
            throw new ApiException(ErrorCode.FORBIDDEN, "Admin accounts cannot be registered");
        }
        if (request.role() == Role.RESTAURANT && request.location() == null) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "location is required for a restaurant");
        }
        if (request.password().getBytes(StandardCharsets.UTF_8).length > BCRYPT_MAX_BYTES) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "password is too long");
        }
        String passwordHash = passwords.encode(request.password());
        return respond(transactions.execute(status -> createAccount(request, passwordHash)));
    }

    /** The account and its restaurant or rider profile are saved together or not at all. */
    private User createAccount(RegisterRequest request, String passwordHash) {
        User user = users.create(request.email(), passwordHash, request.name(), request.role());
        switch (request.role()) {
            case RESTAURANT -> restaurants.create(user.getId(), request.location());
            case RIDER -> riders.create(user.getId());
            default -> { }
        }
        return user;
    }

    TokenResponse login(LoginRequest request) {
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        if (attempts.tooMany(email)) {
            throw new ApiException(ErrorCode.TOO_MANY_REQUESTS,
                    "Too many wrong passwords. Please try again in 15 minutes");
        }
        Optional<User> user = users.findByEmail(request.email());
        // Always check a hash, so response time does not reveal whether the email exists.
        boolean matches = passwords.matches(
                request.password(), user.map(User::getPasswordHash).orElse(dummyHash));
        if (!matches || !user.get().isActive()) {
            attempts.failed(email);
            throw new ApiException(ErrorCode.UNAUTHENTICATED, "Invalid email or password");
        }
        attempts.succeeded(email);
        return respond(user.get());
    }

    private TokenResponse respond(User user) {
        return new TokenResponse(user.getId(), user.getRole(), tokens.issue(user));
    }
}
