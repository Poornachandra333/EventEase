package com.eventease.config;

import com.eventease.entity.User;
import com.eventease.enums.Role;
import com.eventease.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * DataSeeder runs once at application startup.
 * Creates a default ADMIN user if no admin account exists in the database.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DataSeeder implements CommandLineRunner {

    @Value("${app.admin.email:admin@eventease.com}")
    private String adminEmail;

    @Value("${app.admin.name:EventEase Admin}")
    private String adminName;

    @Value("${app.admin.password}")
    private String adminPassword;

    private final UserRepository  userRepository;
    private final PasswordEncoder passwordEncoder;

    @Override
    public void run(String... args) {
        if (adminPassword == null || adminPassword.length() < 16) {
            throw new IllegalStateException("ADMIN_PASSWORD must contain at least 16 characters");
        }

        if (userRepository.existsByEmail(adminEmail)) {
            log.info("DataSeeder: Admin user already exists — skipping seed.");
            return;
        }

        User admin = User.builder()
                .name(adminName)
                .email(adminEmail)
                .password(passwordEncoder.encode(adminPassword))
                .role(Role.ADMIN)
                .build();

        userRepository.save(admin);
        log.info("DataSeeder: Default ADMIN user created successfully.");
    }
}
