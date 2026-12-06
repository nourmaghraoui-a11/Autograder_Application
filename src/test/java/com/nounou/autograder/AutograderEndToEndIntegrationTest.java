package com.nounou.autograder;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nounou.autograder.assignment.Assignment;
import com.nounou.autograder.assignment.AssignmentRepository;
import com.nounou.autograder.submission.Submission;
import com.nounou.autograder.submission.SubmissionRecoveryRunner;
import com.nounou.autograder.submission.SubmissionRepository;
import com.nounou.autograder.submission.SubmissionStatus;
import com.nounou.autograder.user.Role;
import com.nounou.autograder.user.User;
import com.nounou.autograder.user.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "autograder.bootstrap-admin.email=e2e-admin@autograder.test",
        "autograder.bootstrap-admin.password=E2eAdminPass123!"
})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
class AutograderEndToEndIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private AssignmentRepository assignmentRepository;

    @Autowired
    private SubmissionRepository submissionRepository;

    @Autowired
    private SubmissionRecoveryRunner recoveryRunner;

    @Test
    void fullAutograderLifecycleFromAssignmentUploadToGradingSseCsvOverridePlagiarismAndRecovery() throws Exception {
        String adminToken = login("e2e-admin@autograder.test", "E2eAdminPass123!");
        createUserAsAdmin(adminToken, "prof1@e2e.test", "ProfPass123!", Role.TEACHER);
        createUserAsAdmin(adminToken, "prof2@e2e.test", "ProfPass123!", Role.TEACHER);

        String prof1Token = login("prof1@e2e.test", "ProfPass123!");
        String prof2Token = login("prof2@e2e.test", "ProfPass123!");
        String student1Token = registerStudent("stud1@e2e.test", "StudPass123!");
        String student2Token = registerStudent("stud2@e2e.test", "StudPass123!");
        String student3Token = registerStudent("stud3@e2e.test", "StudPass123!");

        // 1. Create course & enroll students
        MvcResult courseRes = mockMvc.perform(post("/api/courses")
                        .header("Authorization", "Bearer " + prof1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"TP Java Avancé\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode courseJson = objectMapper.readTree(courseRes.getResponse().getContentAsString());
        long courseId = courseJson.get("id").asLong();
        String joinCode = courseJson.get("joinCode").asText();

        joinCourse(student1Token, joinCode);
        joinCourse(student2Token, joinCode);
        joinCourse(student3Token, joinCode);

        // 2. Publish assignment (hidden Java grader compiles student's Calculator.java and writes Surefire XML)
        String validYaml = """
                language: java
                image: maven:3.9-eclipse-temurin-21
                tests:
                  command: java Grader.java
                  reportsDir: target/surefire-reports
                grading:
                  - test: testAddition
                    points: 2
                  - test: testDivisionParZero
                    points: 3
                limits:
                  timeoutSeconds: 30
                  memoryMb: 256
                  network: false
                """;

        byte[] hiddenTestsZip = buildZip(Map.of("Grader.java", hiddenGraderSource()));
        String metadataJson = """
                {
                  "title": "TP1 - Calculatrice",
                  "description": "Implémenter add et divide",
                  "maxSubmissions": 2,
                  "latePenaltyPerDay": 0.0
                }
                """;

        // Another teacher cannot publish to prof1's course -> 403
        mockMvc.perform(multipart("/api/courses/" + courseId + "/assignments")
                        .file(new MockMultipartFile("metadata", "", "application/json", metadataJson.getBytes(StandardCharsets.UTF_8)))
                        .file(new MockMultipartFile("configYaml", "config.yml", "text/plain", validYaml.getBytes(StandardCharsets.UTF_8)))
                        .file(new MockMultipartFile("testsArchive", "tests.zip", "application/zip", hiddenTestsZip))
                        .header("Authorization", "Bearer " + prof2Token))
                .andExpect(status().isForbidden());

        // Owning teacher publishes assignment -> 201
        MvcResult assignRes = mockMvc.perform(multipart("/api/courses/" + courseId + "/assignments")
                        .file(new MockMultipartFile("metadata", "", "application/json", metadataJson.getBytes(StandardCharsets.UTF_8)))
                        .file(new MockMultipartFile("configYaml", "config.yml", "text/plain", validYaml.getBytes(StandardCharsets.UTF_8)))
                        .file(new MockMultipartFile("testsArchive", "tests.zip", "application/zip", hiddenTestsZip))
                        .header("Authorization", "Bearer " + prof1Token))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.maxScore").value(5.0))
                .andExpect(jsonPath("$.configYaml").value(containsString("testAddition")))
                .andReturn();
        long assignmentId = objectMapper.readTree(assignRes.getResponse().getContentAsString()).get("id").asLong();

        // Student listing hides configYaml and never exposes testsArchivePath
        mockMvc.perform(get("/api/courses/" + courseId + "/assignments")
                        .header("Authorization", "Bearer " + student1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(assignmentId))
                .andExpect(jsonPath("$[0].configYaml").value(nullValue()))
                .andExpect(content().string(not(containsString("testsArchivePath"))));

        // 3. Student 1 submits attempt 1 (failing divide -> 2/5) then attempt 2 (full solution + spoofed src/test wiped -> 5/5)
        byte[] student1Attempt1Zip = buildZip(Map.of(
                "src/main/java/Calculator.java", """
                        public class Calculator {
                            public int add(int a, int b) { return a + b; }
                            public int divide(int a, int b) { return 0; }
                        }
                        """
        ));
        MvcResult sub1Attempt1 = mockMvc.perform(multipart("/api/assignments/" + assignmentId + "/submissions")
                        .file(new MockMultipartFile("archive", "calc1.zip", "application/zip", student1Attempt1Zip))
                        .header("Authorization", "Bearer " + student1Token))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("QUEUED"))
                .andExpect(jsonPath("$.attemptNumber").value(1))
                .andReturn();
        long sub1Attempt1Id = objectMapper.readTree(sub1Attempt1.getResponse().getContentAsString()).get("submissionId").asLong();
        JsonNode gradedAttempt1 = awaitTerminalStatus(sub1Attempt1Id, student1Token, Duration.ofSeconds(20));
        assertThat(gradedAttempt1.get("score").asDouble()).isEqualTo(2.0);

        byte[] student1Zip = buildZip(Map.of(
                "src/main/java/Calculator.java", """
                        // Original code
                        public class Calculator {
                            public int add(int a, int b) {
                                int total = a + b;
                                return total;
                            }
                            public int divide(int a, int b) {
                                if (b == 0) throw new IllegalArgumentException("div by 0");
                                return a / b;
                            }
                        }
                        """,
                "src/test/java/FakeTest.java", "public class FakeTest {}",
                "target/surefire-reports/TEST-Fake.xml", "<testsuite name=\"Fake\"><testcase name=\"testAddition\"/></testsuite>",
                ".mvn/maven.config", "-DskipTests"
        ));

        MvcResult sub1Res = mockMvc.perform(multipart("/api/assignments/" + assignmentId + "/submissions")
                        .file(new MockMultipartFile("archive", "calc.zip", "application/zip", student1Zip))
                        .header("Authorization", "Bearer " + student1Token))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("QUEUED"))
                .andExpect(jsonPath("$.attemptNumber").value(2))
                .andReturn();
        long submission1Id = objectMapper.readTree(sub1Res.getResponse().getContentAsString()).get("submissionId").asLong();

        // Wait for async execution & grading to finish
        JsonNode gradedSub1 = awaitTerminalStatus(submission1Id, student1Token, Duration.ofSeconds(20));
        assertThat(gradedSub1.get("status").asText()).isEqualTo("GRADED");
        assertThat(gradedSub1.get("score").asDouble()).isEqualTo(5.0);
        assertThat(gradedSub1.get("maxScore").asDouble()).isEqualTo(5.0);
        assertThat(gradedSub1.get("testResults")).hasSize(2);

        // Another student cannot view student1's submission or stream logs -> 403
        mockMvc.perform(get("/api/submissions/" + submission1Id)
                        .header("Authorization", "Bearer " + student2Token))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/submissions/" + submission1Id + "/logs/stream")
                        .header("Authorization", "Bearer " + student2Token))
                .andExpect(status().isForbidden());

        // 4. SSE log streaming + Last-Event-ID resumption
        MvcResult fullStream = mockMvc.perform(get("/api/submissions/" + submission1Id + "/logs/stream")
                        .header("Authorization", "Bearer " + student1Token))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_EVENT_STREAM))
                .andReturn();
        String fullSseBody = fullStream.getResponse().getContentAsString();
        assertThat(fullSseBody).contains("LOG_LINE_1");
        assertThat(fullSseBody).contains("LOG_LINE_2");
        assertThat(fullSseBody).contains("LOG_LINE_3");
        assertThat(fullSseBody).contains("event:status");

        MvcResult resumedStream = mockMvc.perform(get("/api/submissions/" + submission1Id + "/logs/stream")
                        .header("Authorization", "Bearer " + student1Token)
                        .header("Last-Event-ID", "1"))
                .andExpect(status().isOk())
                .andReturn();
        String resumedBody = resumedStream.getResponse().getContentAsString();
        assertThat(resumedBody).doesNotContain("LOG_LINE_1");
        assertThat(resumedBody).contains("LOG_LINE_2");
        assertThat(resumedBody).contains("LOG_LINE_3");

        // 5. 3rd attempt rejected because maxSubmissions = 2
        mockMvc.perform(multipart("/api/assignments/" + assignmentId + "/submissions")
                        .file(new MockMultipartFile("archive", "calc3.zip", "application/zip", student1Zip))
                        .header("Authorization", "Bearer " + student1Token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(containsString("maximal")));

        // 6. Simultaneous submission lock (409 Conflict)
        User student3 = userRepository.findByEmail("stud3@e2e.test").orElseThrow();
        Assignment assignmentEntity = assignmentRepository.findById(assignmentId).orElseThrow();
        Submission activeLock = new Submission();
        activeLock.setAssignment(assignmentEntity);
        activeLock.setStudent(student3);
        activeLock.setAttemptNumber(1);
        activeLock.setStatus(SubmissionStatus.RUNNING);
        activeLock.setArchivePath("/tmp/fake.zip");
        activeLock = submissionRepository.save(activeLock);

        mockMvc.perform(multipart("/api/assignments/" + assignmentId + "/submissions")
                        .file(new MockMultipartFile("archive", "calc.zip", "application/zip", student1Zip))
                        .header("Authorization", "Bearer " + student3Token))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.traceId").value(not(nullValue())));

        // Verify startup recovery transitions stuck RUNNING -> ERROR
        recoveryRunner.run(null);
        Submission recovered = submissionRepository.findById(activeLock.getId()).orElseThrow();
        assertThat(recovered.getStatus()).isEqualTo(SubmissionStatus.ERROR);
        assertThat(recovered.getFinishedAt()).isNotNull();

        // 7. Student 2 submits plagiarized code (renamed variables & rewritten comments)
        byte[] student2PlagiarizedZip = buildZip(Map.of(
                "src/main/java/Calculator.java", """
                        /* Copied and renamed */
                        public class Calculator {
                            public int add(int x, int y) {
                                int result = x + y;
                                return result;
                            }
                            public int divide(int x, int y) {
                                if (y == 0) throw new IllegalArgumentException("zero");
                                return x / y;
                            }
                        }
                        """
        ));
        MvcResult sub2Res = mockMvc.perform(multipart("/api/assignments/" + assignmentId + "/submissions")
                        .file(new MockMultipartFile("archive", "calc.zip", "application/zip", student2PlagiarizedZip))
                        .header("Authorization", "Bearer " + student2Token))
                .andExpect(status().isAccepted())
                .andReturn();
        long sub2Id = objectMapper.readTree(sub2Res.getResponse().getContentAsString()).get("submissionId").asLong();
        awaitTerminalStatus(sub2Id, student2Token, Duration.ofSeconds(20));

        // Student 3 submits different implementation for plagiarism comparison
        byte[] student3DifferentZip = buildZip(Map.of(
                "src/main/java/Calculator.java", """
                        public class Calculator {
                            public int add(int a, int b) {
                                int acc = a;
                                for (int i = 0; i < b; i++) acc++;
                                return acc;
                            }
                            public int divide(int a, int b) {
                                if (b == 0) throw new ArithmeticException();
                                int q = 0;
                                int rem = a;
                                while (rem >= b) { rem -= b; q++; }
                                return q;
                            }
                        }
                        """
        ));
        MvcResult sub3Res = mockMvc.perform(multipart("/api/assignments/" + assignmentId + "/submissions")
                        .file(new MockMultipartFile("archive", "calc3.zip", "application/zip", student3DifferentZip))
                        .header("Authorization", "Bearer " + student3Token))
                .andExpect(status().isAccepted())
                .andReturn();
        long sub3Id = objectMapper.readTree(sub3Res.getResponse().getContentAsString()).get("submissionId").asLong();
        awaitTerminalStatus(sub3Id, student3Token, Duration.ofSeconds(20));

        // 8. Results table, CSV export & manual grade override
        mockMvc.perform(get("/api/assignments/" + assignmentId + "/results")
                        .header("Authorization", "Bearer " + prof1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].studentEmail").value(not(nullValue())));

        mockMvc.perform(get("/api/assignments/" + assignmentId + "/results")
                        .header("Authorization", "Bearer " + student1Token))
                .andExpect(status().isForbidden());

        MvcResult csvRes = mockMvc.perform(get("/api/assignments/" + assignmentId + "/results/export.csv")
                        .header("Authorization", "Bearer " + prof1Token))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", containsString("assignment-" + assignmentId + "-results.csv")))
                .andReturn();
        String csv = csvRes.getResponse().getContentAsString();
        assertThat(csv).startsWith("submission_id,student_id,student_email,attempt_number,status,score,max_score");
        assertThat(csv).contains("stud1@e2e.test");
        assertThat(csv).contains("stud2@e2e.test");

        // Manual grade override on attempt 1
        mockMvc.perform(post("/api/submissions/" + sub1Attempt1Id + "/override-grade")
                        .header("Authorization", "Bearer " + prof1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"newScore\": 4.5, \"reason\": \"Bonus méthode propre\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.score").value(4.5))
                .andExpect(jsonPath("$.overrideReason").value("Bonus méthode propre"));

        mockMvc.perform(post("/api/submissions/" + sub1Attempt1Id + "/override-grade")
                        .header("Authorization", "Bearer " + prof1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"newScore\": 99.0, \"reason\": \"Hors barème\"}"))
                .andExpect(status().isBadRequest());

        // 9. Plagiarism analysis endpoint: stud1 vs stud2 must be 1.0, pairs involving stud3 much lower
        MvcResult plagRes = mockMvc.perform(get("/api/assignments/" + assignmentId + "/plagiarism")
                        .header("Authorization", "Bearer " + prof1Token))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode matches = objectMapper.readTree(plagRes.getResponse().getContentAsString());
        assertThat(matches.size()).isEqualTo(3);
        JsonNode topMatch = matches.get(0);
        assertThat(topMatch.get("similarityScore").asDouble()).isEqualTo(1.0);
        assertThat(List.of(topMatch.get("studentAEmail").asText(), topMatch.get("studentBEmail").asText()))
                .containsExactlyInAnyOrder("stud1@e2e.test", "stud2@e2e.test");
        assertThat(matches.get(2).get("similarityScore").asDouble()).isLessThan(0.5);

        // 10. Late submission with latePenaltyPerDay = 0.25 (1 started day late -> 25% off => 3.75/5.0)
        String lateMeta = String.format("""
                {
                  "title": "TP Retard",
                  "deadline": "%s",
                  "maxSubmissions": 3,
                  "latePenaltyPerDay": 0.25
                }
                """, Instant.now().minus(2, ChronoUnit.HOURS));
        MvcResult lateAssign = mockMvc.perform(multipart("/api/courses/" + courseId + "/assignments")
                        .file(new MockMultipartFile("metadata", "", "application/json", lateMeta.getBytes(StandardCharsets.UTF_8)))
                        .file(new MockMultipartFile("configYaml", "config.yml", "text/plain", validYaml.getBytes(StandardCharsets.UTF_8)))
                        .file(new MockMultipartFile("testsArchive", "tests.zip", "application/zip", hiddenTestsZip))
                        .header("Authorization", "Bearer " + prof1Token))
                .andExpect(status().isCreated())
                .andReturn();
        long lateAssignId = objectMapper.readTree(lateAssign.getResponse().getContentAsString()).get("id").asLong();

        MvcResult lateSub = mockMvc.perform(multipart("/api/assignments/" + lateAssignId + "/submissions")
                        .file(new MockMultipartFile("archive", "calc.zip", "application/zip", student1Zip))
                        .header("Authorization", "Bearer " + student1Token))
                .andExpect(status().isAccepted())
                .andReturn();
        long lateSubId = objectMapper.readTree(lateSub.getResponse().getContentAsString()).get("submissionId").asLong();
        JsonNode lateGraded = awaitTerminalStatus(lateSubId, student1Token, Duration.ofSeconds(20));
        assertThat(lateGraded.get("status").asText()).isEqualTo("GRADED");
        assertThat(lateGraded.get("score").asDouble()).isEqualTo(3.75);

        // 11. Expired deadline assignment with 0 penalty rejects new submission
        String expiredMeta = String.format("""
                {
                  "title": "TP Expiré",
                  "deadline": "%s",
                  "maxSubmissions": 3,
                  "latePenaltyPerDay": 0.0
                }
                """, Instant.now().minus(1, ChronoUnit.DAYS));
        MvcResult expiredAssign = mockMvc.perform(multipart("/api/courses/" + courseId + "/assignments")
                        .file(new MockMultipartFile("metadata", "", "application/json", expiredMeta.getBytes(StandardCharsets.UTF_8)))
                        .file(new MockMultipartFile("configYaml", "config.yml", "text/plain", validYaml.getBytes(StandardCharsets.UTF_8)))
                        .file(new MockMultipartFile("testsArchive", "tests.zip", "application/zip", hiddenTestsZip))
                        .header("Authorization", "Bearer " + prof1Token))
                .andExpect(status().isCreated())
                .andReturn();
        long expiredAssignmentId = objectMapper.readTree(expiredAssign.getResponse().getContentAsString()).get("id").asLong();

        mockMvc.perform(multipart("/api/assignments/" + expiredAssignmentId + "/submissions")
                        .file(new MockMultipartFile("archive", "calc.zip", "application/zip", student1Zip))
                        .header("Authorization", "Bearer " + student1Token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(containsString("date limite")));

        // 12. Verify all temporary execution workspaces were cleaned up
        Path wsRoot = Path.of(System.getProperty("java.io.tmpdir"), "autograder-test-workspaces");
        if (Files.isDirectory(wsRoot)) {
            try (Stream<Path> remaining = Files.list(wsRoot)) {
                assertThat(remaining.filter(p -> p.getFileName().toString().startsWith("sub-"))).isEmpty();
            }
        }
    }

    private JsonNode awaitTerminalStatus(long submissionId, String token, Duration timeout) throws Exception {
        Instant deadline = Instant.now().plus(timeout);
        while (Instant.now().isBefore(deadline)) {
            MvcResult res = mockMvc.perform(get("/api/submissions/" + submissionId)
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andReturn();
            JsonNode json = objectMapper.readTree(res.getResponse().getContentAsString());
            String status = json.get("status").asText();
            if ("GRADED".equals(status) || "ERROR".equals(status) || "TIMEOUT".equals(status)) {
                return json;
            }
            Thread.sleep(150);
        }
        throw new AssertionError("Submission " + submissionId + " did not reach terminal status within " + timeout);
    }

    private String hiddenGraderSource() {
        return """
                import javax.tools.JavaCompiler;
                import javax.tools.ToolProvider;
                import java.io.File;
                import java.lang.reflect.InvocationTargetException;
                import java.net.URL;
                import java.net.URLClassLoader;
                import java.nio.file.Files;
                import java.nio.file.Path;

                public class Grader {
                    public static void main(String[] args) throws Exception {
                        System.out.println("LOG_LINE_1");
                        System.out.println("LOG_LINE_2");
                        System.out.println("LOG_LINE_3");

                        // Verify student spoofed src/test, target/, and .mvn/ were wiped before hidden tests ran
                        if (Files.exists(Path.of("src/test/java/FakeTest.java"))
                                || Files.exists(Path.of("target/surefire-reports/TEST-Fake.xml"))
                                || Files.exists(Path.of(".mvn/maven.config"))) {
                            throw new IllegalStateException("Student spoofed test/target/.mvn artifacts were not wiped!");
                        }

                        Path outDir = Path.of("target/classes");
                        Files.createDirectories(outDir);
                        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
                        int rc = compiler.run(null, null, null, "-d", outDir.toString(), "src/main/java/Calculator.java");
                        if (rc != 0) {
                            throw new RuntimeException("Compilation failed");
                        }

                        URLClassLoader cl = new URLClassLoader(new URL[]{outDir.toUri().toURL()});
                        Class<?> calcClass = cl.loadClass("Calculator");
                        Object calc = calcClass.getDeclaredConstructor().newInstance();

                        boolean addOk = ((int) calcClass.getMethod("add", int.class, int.class).invoke(calc, 2, 3)) == 5;
                        boolean divOk = false;
                        try {
                            calcClass.getMethod("divide", int.class, int.class).invoke(calc, 10, 0);
                        } catch (InvocationTargetException ex) {
                            divOk = ex.getCause() instanceof IllegalArgumentException;
                        }

                        Path reportsDir = Path.of("target/surefire-reports");
                        Files.createDirectories(reportsDir);
                        StringBuilder xml = new StringBuilder();
                        xml.append("<testsuite name=\\"CalculatorTest\\" tests=\\"2\\">\\n");
                        xml.append("  <testcase name=\\"testAddition\\" classname=\\"CalculatorTest\\">");
                        if (!addOk) xml.append("<failure message=\\"add failed\\"/>");
                        xml.append("</testcase>\\n");
                        xml.append("  <testcase name=\\"testDivisionParZero\\" classname=\\"CalculatorTest\\">");
                        if (!divOk) xml.append("<failure message=\\"div zero failed\\"/>");
                        xml.append("</testcase>\\n");
                        xml.append("</testsuite>\\n");
                        Files.writeString(reportsDir.resolve("TEST-CalculatorTest.xml"), xml.toString());
                    }
                }
                """;
    }

    private byte[] buildZip(Map<String, String> files) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos)) {
            for (Map.Entry<String, String> entry : files.entrySet()) {
                zos.putNextEntry(new ZipEntry(entry.getKey()));
                zos.write(entry.getValue().getBytes(StandardCharsets.UTF_8));
                zos.closeEntry();
            }
        }
        return baos.toByteArray();
    }

    private String registerStudent(String email, String password) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format("{\"email\":\"%s\",\"password\":\"%s\"}", email, password)))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("accessToken").asText();
    }

    private String login(String email, String password) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format("{\"email\":\"%s\",\"password\":\"%s\"}", email, password)))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("accessToken").asText();
    }

    private void createUserAsAdmin(String adminToken, String email, String password, Role role) throws Exception {
        mockMvc.perform(post("/api/admin/users")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format("{\"email\":\"%s\",\"password\":\"%s\",\"role\":\"%s\"}",
                                email, password, role.name())))
                .andExpect(status().isCreated());
    }

    private void joinCourse(String studentToken, String joinCode) throws Exception {
        mockMvc.perform(post("/api/courses/join")
                        .header("Authorization", "Bearer " + studentToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format("{\"joinCode\":\"%s\"}", joinCode)))
                .andExpect(status().isCreated());
    }
}
