package com.tomatolive.user;

import com.tomatolive.common.error.ApiException;
import com.tomatolive.common.error.ErrorCode;
import java.time.Clock;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserService {

    /** Not a valid BCrypt hash, so no password can ever match it. */
    private static final String NO_PASSWORD = "!";

    private final UserRepository users;
    private final Clock clock;

    public UserService(UserRepository users, Clock clock) {
        this.users = users;
        this.clock = clock;
    }

    @Transactional
    public User create(String email, String passwordHash, String name, Role role) {
        try {
            // Flush now so the unique constraint, not a prior lookup, decides who gets the email.
            return users.saveAndFlush(
                    new User(normalize(email), passwordHash, name, role, false, clock.instant()));
        } catch (DataIntegrityViolationException e) {
            if (!String.valueOf(e.getMessage()).contains("users_email_unique")) {
                throw e;
            }
            throw new ApiException(ErrorCode.CONFLICT, "Email is already registered");
        }
    }

    /** Accounts for the evaluation hook: usable only through the issued token, never by login. */
    @Transactional
    public List<User> createEvaluationUsers(Role role, int count) {
        return users.saveAllAndFlush(IntStream.range(0, count)
                .mapToObj(i -> new User("eval-" + UUID.randomUUID() + "@eval.invalid", NO_PASSWORD,
                        "Evaluation " + role.name().toLowerCase(Locale.ROOT) + " " + (i + 1),
                        role, true, clock.instant()))
                .toList());
    }

    @Transactional(readOnly = true)
    public Optional<User> findByEmail(String email) {
        return users.findByEmail(normalize(email));
    }

    @Transactional(readOnly = true)
    public boolean emailExists(String email) {
        return users.existsByEmail(normalize(email));
    }

    private static String normalize(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
