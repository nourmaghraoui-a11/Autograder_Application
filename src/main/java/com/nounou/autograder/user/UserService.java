package com.nounou.autograder.user;

import com.nounou.autograder.common.exception.ConflictException;
import com.nounou.autograder.user.dto.CreateUserRequest;
import com.nounou.autograder.user.dto.UserResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Administrative user management service.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UserService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    @Transactional
    public UserResponse createUser(CreateUserRequest request) {
        String normalizedEmail = EmailNormalizer.normalize(request.email());
        if (userRepository.existsByEmail(normalizedEmail)) {
            throw new ConflictException("Un compte existe déjà avec cette adresse e-mail.");
        }

        User user = new User();
        user.setEmail(normalizedEmail);
        user.setFullName(request.fullName());
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setRole(request.role());

        User saved = userRepository.save(user);
        log.info("Created user account [userId={}, email={}, role={}]",
                saved.getId(), saved.getEmail(), saved.getRole());
        return UserResponse.from(saved);
    }
}
