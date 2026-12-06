package com.nounou.autograder.user;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;

/**
 * Provisions the initial ADMIN user from environment variables only when no ADMIN account exists yet.
 * Never logs the configured password.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@EnableConfigurationProperties(BootstrapAdminProperties.class)
public class AdminBootstrapRunner implements ApplicationRunner {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final BootstrapAdminProperties properties;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (properties.email() == null || properties.email().isBlank()
                || properties.password() == null || properties.password().isBlank()) {
            return;
        }
        if (userRepository.existsByRole(Role.ADMIN)) {
            log.debug("Skipping bootstrap admin creation because an ADMIN account already exists.");
            return;
        }

        String normalizedEmail = EmailNormalizer.normalize(properties.email());
        if (userRepository.existsByEmail(normalizedEmail)) {
            log.warn("Cannot bootstrap admin: email '{}' is already registered.", normalizedEmail);
            return;
        }

        String rawPassword = properties.password();
        int byteLength = rawPassword.getBytes(StandardCharsets.UTF_8).length;
        if (rawPassword.length() < 8 || byteLength > 72) {
            throw new IllegalStateException(
                    "BOOTSTRAP_ADMIN_PASSWORD must be at least 8 characters and at most 72 UTF-8 bytes.");
        }

        User admin = new User();
        admin.setEmail(normalizedEmail);
        admin.setFullName("Amine Mansouri");
        admin.setPasswordHash(passwordEncoder.encode(rawPassword));
        admin.setRole(Role.ADMIN);
        userRepository.save(admin);

        log.info("Bootstrapped initial ADMIN account [email={}]. Remove BOOTSTRAP_ADMIN_* variables after setup.",
                normalizedEmail);
    }
}
