package com.tomatolive.auth;

import com.tomatolive.user.Role;
import com.tomatolive.user.UserService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/** Creates the configured admin once. An existing account is never changed. */
@Component
class AdminBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);

    private final UserService users;
    private final PasswordEncoder passwords;
    private final String email;
    private final String password;

    AdminBootstrap(UserService users, PasswordEncoder passwords,
            @Value("${tomato.admin.email}") String email, @Value("${tomato.admin.password}") String password) {
        this.users = users;
        this.passwords = passwords;
        this.email = email;
        this.password = password;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (email.isBlank() || password.isBlank() || users.emailExists(email)) {
            return;
        }
        users.create(email, passwords.encode(password), "Administrator", Role.ADMIN);
        log.info("Created the configured admin account");
    }
}
