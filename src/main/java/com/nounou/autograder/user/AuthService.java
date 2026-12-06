package com.nounou.autograder.user;

import com.nounou.autograder.common.exception.ConflictException;
import com.nounou.autograder.common.exception.TooManyRequestsException;
import com.nounou.autograder.common.exception.UnauthorizedException;
import com.nounou.autograder.security.ClientIpResolver;
import com.nounou.autograder.security.JwtService;
import com.nounou.autograder.security.LoginAttemptService;
import com.nounou.autograder.user.dto.AuthResponse;
import com.nounou.autograder.user.dto.LoginRequest;
import com.nounou.autograder.user.dto.RegisterRequest;
import com.nounou.autograder.user.dto.UserResponse;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Handles public student registration and rate-limited user login.
 */
@Slf4j
@Service
public class AuthService {

    private static final String INVALID_CREDENTIALS_MESSAGE = "Identifiants invalides.";
    private static final String TOO_MANY_ATTEMPTS_MESSAGE =
            "Trop de tentatives de connexion échouées. Veuillez réessayer plus tard.";

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final LoginAttemptService loginAttemptService;
    private final ClientIpResolver clientIpResolver;
    private final String dummyPasswordHash;
    private final boolean allowSelfRoleRegistration;

    public AuthService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            LoginAttemptService loginAttemptService,
            ClientIpResolver clientIpResolver,
            @Value("${autograder.security.allow-self-role-registration:false}") boolean allowSelfRoleRegistration) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.loginAttemptService = loginAttemptService;
        this.clientIpResolver = clientIpResolver;
        this.allowSelfRoleRegistration = allowSelfRoleRegistration;
        // Precompute a valid BCrypt hash with the active strength so unknown-email logins perform constant-cost work.
        this.dummyPasswordHash = passwordEncoder.encode(UUID.randomUUID().toString());
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        String normalizedEmail = EmailNormalizer.normalize(request.email());
        if (userRepository.existsByEmail(normalizedEmail)) {
            throw new ConflictException("Un compte existe déjà avec cette adresse e-mail.");
        }

        User user = new User();
        user.setEmail(normalizedEmail);
        user.setFullName(request.fullName());
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        Role resolvedRole = (allowSelfRoleRegistration && request.role() != null)
                ? request.role()
                : Role.STUDENT;
        user.setRole(resolvedRole);

        User saved = userRepository.save(user);
        log.info("Registered new student account [userId={}, email={}]", saved.getId(), saved.getEmail());

        String token = jwtService.generateToken(saved);
        return new AuthResponse(token, "Bearer", jwtService.getExpirationSeconds(), UserResponse.from(saved));
    }

    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest request, HttpServletRequest httpRequest) {
        String normalizedEmail = EmailNormalizer.normalize(request.email());
        String clientIp = clientIpResolver.resolve(httpRequest);

        if (loginAttemptService.isBlocked(normalizedEmail, clientIp)) {
            log.warn("Login blocked due to rate limit [email={}, ip={}]", normalizedEmail, clientIp);
            throw new TooManyRequestsException(TOO_MANY_ATTEMPTS_MESSAGE);
        }

        User user = userRepository.findByEmail(normalizedEmail).orElse(null);
        if (user == null) {
            passwordEncoder.matches(request.password(), dummyPasswordHash);
            loginAttemptService.recordFailure(normalizedEmail, clientIp);
            throw new UnauthorizedException(INVALID_CREDENTIALS_MESSAGE);
        }

        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            loginAttemptService.recordFailure(normalizedEmail, clientIp);
            throw new UnauthorizedException(INVALID_CREDENTIALS_MESSAGE);
        }

        loginAttemptService.recordSuccess(normalizedEmail, clientIp);
        String token = jwtService.generateToken(user);
        return new AuthResponse(token, "Bearer", jwtService.getExpirationSeconds(), UserResponse.from(user));
    }
}
