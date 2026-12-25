package com.tomatolive.auth;

import java.time.Duration;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

/**
 * Counts wrong passwords per email in Redis, so nobody can try passwords for long. It counts emails and not
 * addresses, because everyone using the web app arrives from the web app's servers.
 */
@Component
class LoginAttempts {

    static final String KEY = "login:failed:";
    private static final int LIMIT = 10;
    private static final Duration WINDOW = Duration.ofMinutes(15);

    /** One script, so a count can never be left without an end. */
    private static final RedisScript<Long> COUNT = RedisScript.of("""
            local failed = redis.call('INCR', KEYS[1])
            if failed == 1 then redis.call('EXPIRE', KEYS[1], ARGV[1]) end
            return failed
            """, Long.class);
    private static final Logger log = LoggerFactory.getLogger(LoginAttempts.class);

    private final StringRedisTemplate redis;

    LoginAttempts(StringRedisTemplate redis) {
        this.redis = redis;
    }

    boolean tooMany(String email) {
        try {
            String failed = redis.opsForValue().get(KEY + email);
            return failed != null && Integer.parseInt(failed) >= LIMIT;
        } catch (DataAccessException e) {
            return ignore(e);
        }
    }

    void failed(String email) {
        try {
            redis.execute(COUNT, List.of(KEY + email), String.valueOf(WINDOW.toSeconds()));
        } catch (DataAccessException e) {
            ignore(e);
        }
    }

    void succeeded(String email) {
        try {
            redis.delete(KEY + email);
        } catch (DataAccessException e) {
            ignore(e);
        }
    }

    /** Signing in must keep working while Redis is down. */
    private static boolean ignore(DataAccessException e) {
        log.warn("Wrong passwords are not counted right now: {}", e.toString());
        return false;
    }
}
