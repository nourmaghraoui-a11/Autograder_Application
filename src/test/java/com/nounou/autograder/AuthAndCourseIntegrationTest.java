package com.nounou.autograder;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nounou.autograder.security.SecurityProperties;
import com.nounou.autograder.user.Role;
import com.nounou.autograder.user.User;
import com.nounou.autograder.user.UserRepository;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "autograder.bootstrap-admin.email=admin@autograder.test",
        "autograder.bootstrap-admin.password=AdminBootstrapPass123!"
})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
class AuthAndCourseIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private SecurityProperties securityProperties;

    private SecretKey secretKey;

    @BeforeEach
    void setUp() {
        secretKey = Keys.hmacShaKeyFor(
                securityProperties.jwt().secret().getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void bootstrapAdminIsCreatedAndIdempotent() {
        User admin = userRepository.findByEmail("admin@autograder.test").orElseThrow();
        assertThat(admin.getRole()).isEqualTo(Role.ADMIN);
        assertThat(passwordEncoder.matches("AdminBootstrapPass123!", admin.getPasswordHash())).isTrue();
    }

    @Test
    void publicRegistrationIgnoresRoleTeacherAndNeverExposesPasswordHash() throws Exception {
        String payload = """
                {
                  "email": "student-role-test@example.com",
                  "password": "StrongPassword123!",
                  "role": "TEACHER"
                }
                """;

        MvcResult result = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.accessToken").value(notNullValue()))
                .andExpect(jsonPath("$.user.email").value("student-role-test@example.com"))
                .andExpect(jsonPath("$.user.role").value("STUDENT"))
                .andExpect(content().string(not(containsString("passwordHash"))))
                .andExpect(content().string(not(containsString("StrongPassword123!"))))
                .andReturn();

        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        assertThat(json.get("user").get("role").asText()).isEqualTo("STUDENT");
    }

    @Test
    void emailIsNormalizedOnRegisterAndLogin() throws Exception {
        String registerPayload = """
                {
                  "email": "  Alice.Dupont@Example.COM ",
                  "password": "StrongPassword123!"
                }
                """;

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerPayload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.user.email").value("alice.dupont@example.com"));

        // Duplicate with different casing must conflict
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"ALICE.DUPONT@example.com\",\"password\":\"StrongPassword123!\"}"))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.traceId").value(notNullValue()));

        // Login with uppercase succeeds
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"ALICE.DUPONT@example.com\",\"password\":\"StrongPassword123!\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").value(notNullValue()))
                .andExpect(jsonPath("$.user.email").value("alice.dupont@example.com"));
    }

    @Test
    void validatesPasswordMinCharsAndMax72Bytes() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"short@example.com\",\"password\":\"short\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.traceId").value(notNullValue()));

        String over72Bytes = "a".repeat(73);
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"long@example.com\",\"password\":\"" + over72Bytes + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.traceId").value(notNullValue()));
    }

    @Test
    void loginReturnsIdenticalErrorForUnknownEmailAndWrongPasswordAndRateLimits() throws Exception {
        registerStudent("ratelimit@example.com", "CorrectPass123!");

        MvcResult unknownEmail = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"does-not-exist@example.com\",\"password\":\"AnyPassword123!\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Identifiants invalides."))
                .andExpect(jsonPath("$.traceId").value(notNullValue()))
                .andReturn();

        MvcResult wrongPassword = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"ratelimit@example.com\",\"password\":\"WrongPassword123!\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Identifiants invalides."))
                .andExpect(jsonPath("$.traceId").value(notNullValue()))
                .andReturn();

        JsonNode uJson = objectMapper.readTree(unknownEmail.getResponse().getContentAsString());
        JsonNode wJson = objectMapper.readTree(wrongPassword.getResponse().getContentAsString());
        assertThat(uJson.get("title").asText()).isEqualTo(wJson.get("title").asText());
        assertThat(uJson.get("detail").asText()).isEqualTo(wJson.get("detail").asText());

        // 4 more failed attempts -> total 5 failures for ratelimit@example.com
        for (int i = 0; i < 4; i++) {
            mockMvc.perform(post("/api/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"ratelimit@example.com\",\"password\":\"WrongPassword123!\"}"))
                    .andExpect(status().isUnauthorized());
        }

        // 6th attempt must be rate-limited (even with correct password!)
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"ratelimit@example.com\",\"password\":\"CorrectPass123!\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.traceId").value(notNullValue()));
    }

    @Test
    void rejectsMissingExpiredForgedAlgNoneAndNoExpTokensWithProblemDetail() throws Exception {
        String studentToken = registerStudent("jwt-checks@example.com", "StrongPass123!");
        Long userId = userRepository.findByEmail("jwt-checks@example.com").orElseThrow().getId();

        // 1. No token
        mockMvc.perform(get("/api/courses"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.traceId").value(notNullValue()));

        // 2. Expired token
        Instant past = Instant.now().minus(5, ChronoUnit.MINUTES);
        String expiredToken = Jwts.builder()
                .issuer(securityProperties.jwt().issuer())
                .audience().add(securityProperties.jwt().audience()).and()
                .subject(String.valueOf(userId))
                .issuedAt(Date.from(past.minus(30, ChronoUnit.MINUTES)))
                .expiration(Date.from(past))
                .signWith(secretKey, Jwts.SIG.HS256)
                .compact();
        mockMvc.perform(get("/api/courses").header("Authorization", "Bearer " + expiredToken))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.traceId").value(notNullValue()));

        // 3. Tampered/forged token
        String[] parts = studentToken.split("\\.");
        String forged = parts[0] + "." + parts[1] + "." + parts[2].substring(0, parts[2].length() - 2) + "AA";
        mockMvc.perform(get("/api/courses").header("Authorization", "Bearer " + forged))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.traceId").value(notNullValue()));

        // 4. alg: none token
        String header = Base64.getUrlEncoder().withoutPadding()
                .encodeToString("{\"alg\":\"none\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));
        long exp = Instant.now().plus(30, ChronoUnit.MINUTES).getEpochSecond();
        String payload = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(String.format("{\"iss\":\"%s\",\"aud\":\"%s\",\"sub\":\"%d\",\"exp\":%d}",
                        securityProperties.jwt().issuer(), securityProperties.jwt().audience(), userId, exp)
                        .getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(get("/api/courses").header("Authorization", "Bearer " + header + "." + payload + "."))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.traceId").value(notNullValue()));

        // 5. Token missing exp claim
        String noExpToken = Jwts.builder()
                .issuer(securityProperties.jwt().issuer())
                .audience().add(securityProperties.jwt().audience()).and()
                .subject(String.valueOf(userId))
                .issuedAt(new Date())
                .signWith(secretKey, Jwts.SIG.HS256)
                .compact();
        mockMvc.perform(get("/api/courses").header("Authorization", "Bearer " + noExpToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.traceId").value(notNullValue()));
    }

    @Test
    void validTokenReflectsImmediateRoleChangeAndUserDeletion() throws Exception {
        String userToken = registerStudent("dynamic-role@example.com", "StrongPass123!");
        User user = userRepository.findByEmail("dynamic-role@example.com").orElseThrow();

        // Initially STUDENT: cannot create a course (403 ProblemDetail)
        mockMvc.perform(post("/api/courses")
                        .header("Authorization", "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Algo 101\"}"))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.traceId").value(notNullValue()));

        // Promote to TEACHER in DB without issuing a new JWT
        user.setRole(Role.TEACHER);
        userRepository.save(user);

        // Same token must now immediately allow creating a course!
        mockMvc.perform(post("/api/courses")
                        .header("Authorization", "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Algo 101\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Algo 101"));

        // Now delete the user -> same token must immediately be rejected with 401
        // First delete the course owned by user so FK allows deletion
        userRepository.flush();
        // Create another user purely for deletion check
        String doomedToken = registerStudent("doomed-user@example.com", "StrongPass123!");
        User doomed = userRepository.findByEmail("doomed-user@example.com").orElseThrow();
        userRepository.delete(doomed);

        mockMvc.perform(get("/api/courses")
                        .header("Authorization", "Bearer " + doomedToken))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.traceId").value(notNullValue()));
    }

    @Test
    void enforcesCourseOwnershipJoinCodeVisibilityAndJoinRateLimit() throws Exception {
        String adminToken = login("admin@autograder.test", "AdminBootstrapPass123!");
        String studentToken = registerStudent("enrolled-student@example.com", "StrongPass123!");
        String outsiderStudentToken = registerStudent("outsider-student@example.com", "StrongPass123!");

        // Student cannot call admin endpoint
        mockMvc.perform(post("/api/admin/users")
                        .header("Authorization", "Bearer " + studentToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"t1@example.com\",\"password\":\"StrongPass123!\",\"role\":\"TEACHER\"}"))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.traceId").value(notNullValue()));

        // Admin creates two teachers
        createUserAsAdmin(adminToken, "teacher1@example.com", "TeacherPass123!", Role.TEACHER);
        createUserAsAdmin(adminToken, "teacher2@example.com", "TeacherPass123!", Role.TEACHER);
        String teacher1Token = login("teacher1@example.com", "TeacherPass123!");
        String teacher2Token = login("teacher2@example.com", "TeacherPass123!");

        // Teacher 1 creates a course -> joinCode returned (>= 8 alphanumeric chars)
        MvcResult createCourseResult = mockMvc.perform(post("/api/courses")
                        .header("Authorization", "Bearer " + teacher1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Programmation Java\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.joinCode").value(notNullValue()))
                .andReturn();

        JsonNode courseJson = objectMapper.readTree(createCourseResult.getResponse().getContentAsString());
        long courseId = courseJson.get("id").asLong();
        String joinCode = courseJson.get("joinCode").asText();
        assertThat(joinCode).matches("^[A-Z0-9]{8,}$");

        // Enrolled student joins course
        mockMvc.perform(post("/api/courses/join")
                        .header("Authorization", "Bearer " + studentToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"joinCode\":\"" + joinCode + "\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.courseId").value(courseId));

        // Duplicate join rejected with 409
        mockMvc.perform(post("/api/courses/join")
                        .header("Authorization", "Bearer " + studentToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"joinCode\":\"" + joinCode + "\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.traceId").value(notNullValue()));

        // Student sees their course WITHOUT joinCode
        mockMvc.perform(get("/api/courses")
                        .header("Authorization", "Bearer " + studentToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(courseId))
                .andExpect(jsonPath("$[0].joinCode").value(nullValue()));

        mockMvc.perform(get("/api/courses/" + courseId)
                        .header("Authorization", "Bearer " + studentToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(courseId))
                .andExpect(jsonPath("$.joinCode").value(nullValue()));

        // Owning teacher sees joinCode
        mockMvc.perform(get("/api/courses/" + courseId)
                        .header("Authorization", "Bearer " + teacher1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.joinCode").value(joinCode));

        // Outsider student accessing another student's course -> 403 ProblemDetail
        mockMvc.perform(get("/api/courses/" + courseId)
                        .header("Authorization", "Bearer " + outsiderStudentToken))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.traceId").value(notNullValue()));

        // Another teacher accessing teacher1's course -> 403 ProblemDetail
        mockMvc.perform(get("/api/courses/" + courseId)
                        .header("Authorization", "Bearer " + teacher2Token))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.traceId").value(notNullValue()));

        // Outsider student brute-forcing joinCode gets rate-limited after 5 failed attempts
        for (int i = 0; i < 5; i++) {
            mockMvc.perform(post("/api/courses/join")
                            .header("Authorization", "Bearer " + outsiderStudentToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"joinCode\":\"WRONGCOD\"}"))
                    .andExpect(status().isNotFound());
        }
        mockMvc.perform(post("/api/courses/join")
                        .header("Authorization", "Bearer " + outsiderStudentToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"joinCode\":\"" + joinCode + "\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.traceId").value(notNullValue()));
    }

    private String registerStudent(String email, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format("{\"email\":\"%s\",\"password\":\"%s\"}", email, password)))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("accessToken").asText();
    }

    private String login(String email, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format("{\"email\":\"%s\",\"password\":\"%s\"}", email, password)))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("accessToken").asText();
    }

    private void createUserAsAdmin(String adminToken, String email, String password, Role role) throws Exception {
        mockMvc.perform(post("/api/admin/users")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format("{\"email\":\"%s\",\"password\":\"%s\",\"role\":\"%s\"}",
                                email, password, role.name())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value(role.name()));
    }
}
