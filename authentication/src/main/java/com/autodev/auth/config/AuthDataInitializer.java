package com.autodev.auth.config;

import com.autodev.auth.model.Role;
import com.autodev.auth.model.UserAccount;
import com.autodev.auth.repository.UserAccountRepository;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Ensures default RBAC demo accounts exist on startup with BCrypt-encoded credentials.
 */
@Component
public class AuthDataInitializer implements ApplicationRunner {

    private final UserAccountRepository userAccountRepository;
    private final PasswordEncoder passwordEncoder;

    public AuthDataInitializer(UserAccountRepository userAccountRepository, PasswordEncoder passwordEncoder) {
        this.userAccountRepository = userAccountRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public void run(ApplicationArguments args) {
        seedIfMissing("owner", "owner@autodev.local", "owner123", Role.OWNER);
        seedIfMissing("reviewer", "reviewer@autodev.local", "reviewer123", Role.REVIEWER);
        seedIfMissing("admin", "admin@autodev.local", "admin123", Role.ADMIN);
    }

    private void seedIfMissing(String username, String email, String rawPassword, Role role) {
        if (userAccountRepository.existsByUsername(username)) {
            return;
        }
        UserAccount user = new UserAccount();
        user.setUsername(username);
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(rawPassword));
        user.setRole(role);
        user.setEnabled(true);
        userAccountRepository.save(user);
    }
}
