package com.nounou.autograder.grading;

import com.nounou.autograder.assignment.Assignment;
import com.nounou.autograder.assignment.AssignmentConfig;
import com.nounou.autograder.assignment.AssignmentService;
import com.nounou.autograder.security.AuthenticatedUser;
import com.nounou.autograder.submission.Submission;
import com.nounou.autograder.submission.SubmissionRepository;
import com.nounou.autograder.submission.SubmissionStatus;
import com.nounou.autograder.user.Role;
import com.nounou.autograder.user.User;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class GradingServiceUnitTest {

    @TempDir
    Path tempDir;

    @Test
    void countsMissingTestAsFailureAndAppliesLatePenalty() throws IOException {
        TestResultRepository testResultRepository = mock(TestResultRepository.class);
        when(testResultRepository.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));

        GradingService service = new GradingService(
                testResultRepository,
                null,
                null,
                null,
                null,
                new SurefireReportParser(),
                new LatePenaltyCalculator());

        Path reportsDir = tempDir.resolve("target/surefire-reports");
        Files.createDirectories(reportsDir);
        // Only testAddition is in the XML report; testMissing is absent and must count as failed (0 pts)
        Files.writeString(reportsDir.resolve("TEST-Suite.xml"), """
                <testsuite name="Suite" tests="1">
                  <testcase name="testAddition" classname="Suite" time="0.01"/>
                </testsuite>
                """);

        Assignment assignment = new Assignment();
        Instant deadline = Instant.now().minus(3, ChronoUnit.HOURS);
        assignment.setDeadline(deadline);
        assignment.setLatePenaltyPerDay(0.20); // 1 started day late -> 20% penalty

        Submission submission = new Submission();
        submission.setAssignment(assignment);
        submission.setSubmittedAt(deadline.plus(3, ChronoUnit.HOURS));

        AssignmentConfig config = new AssignmentConfig(
                "java",
                "maven:3.9-eclipse-temurin-21",
                new AssignmentConfig.TestsConfig("mvn -o -q test", "target/surefire-reports"),
                List.of(
                        new AssignmentConfig.GradingRule("testAddition", 5.0),
                        new AssignmentConfig.GradingRule("testMissing", 5.0)
                ),
                new AssignmentConfig.LimitsConfig(30, 256, false));

        GradingService.GradingOutcome outcome = service.gradeAndPersist(submission, config, tempDir);

        // Raw score = 5.0 (testAddition passed, testMissing absent = 0.0)
        // Late penalty = 20% -> final score = 5.0 * (1 - 0.20) = 4.0 / 10.0
        assertThat(outcome.maxScore()).isEqualTo(10.0);
        assertThat(outcome.score()).isEqualTo(4.0);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<TestResult>> captor = ArgumentCaptor.forClass(List.class);
        verify(testResultRepository).saveAll(captor.capture());
        List<TestResult> saved = captor.getValue();
        assertThat(saved).hasSize(2);
        assertThat(saved.get(0).isPassed()).isTrue();
        assertThat(saved.get(0).getPointsEarned()).isEqualTo(5.0);
        assertThat(saved.get(1).isPassed()).isFalse();
        assertThat(saved.get(1).getPointsEarned()).isEqualTo(0.0);
        assertThat(saved.get(1).getMessage()).contains("absent");
    }

    @Test
    void neutralizesCsvFormulaInjectionInExport() {
        SubmissionRepository submissionRepository = mock(SubmissionRepository.class);
        AssignmentService assignmentService = mock(AssignmentService.class);

        User student = new User();
        student.setId(5L);
        student.setEmail("=cmd|' /C calc'!A0@evil.com");

        Submission sub = new Submission();
        sub.setId(12L);
        sub.setStudent(student);
        sub.setAttemptNumber(1);
        sub.setStatus(SubmissionStatus.GRADED);
        sub.setScore(4.0);
        sub.setMaxScore(5.0);
        sub.setSubmittedAt(Instant.parse("2026-12-01T10:00:00Z"));
        sub.setFinishedAt(Instant.parse("2026-12-01T10:00:05Z"));
        sub.setOverrideReason("+SUM(1,2)");

        AuthenticatedUser teacher = new AuthenticatedUser(2L, "prof@example.com", Role.TEACHER);
        when(submissionRepository.findByAssignmentIdWithStudent(1L)).thenReturn(List.of(sub));

        GradingService service = new GradingService(
                null,
                submissionRepository,
                assignmentService,
                null,
                null,
                new SurefireReportParser(),
                new LatePenaltyCalculator());

        String csv = service.exportResultsCsv(1L, teacher);
        assertThat(csv).contains("'=cmd|' /C calc'!A0@evil.com");
        assertThat(csv).contains("'+SUM(1,2)");
    }
}
