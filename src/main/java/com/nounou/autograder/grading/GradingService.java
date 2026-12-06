package com.nounou.autograder.grading;

import com.nounou.autograder.assignment.Assignment;
import com.nounou.autograder.assignment.AssignmentConfig;
import com.nounou.autograder.assignment.AssignmentConfigParser;
import com.nounou.autograder.assignment.AssignmentService;
import com.nounou.autograder.common.exception.BusinessRuleException;
import com.nounou.autograder.common.exception.ResourceNotFoundException;
import com.nounou.autograder.course.CourseService;
import com.nounou.autograder.grading.dto.AssignmentResultResponse;
import com.nounou.autograder.grading.dto.OverrideGradeRequest;
import com.nounou.autograder.security.AuthenticatedUser;
import com.nounou.autograder.submission.Submission;
import com.nounou.autograder.submission.SubmissionRepository;
import com.nounou.autograder.submission.dto.SubmissionResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Computes submission grades strictly from the assignment YAML rubric and Surefire XML reports,
 * applies late penalties, exports assignment results to CSV, and handles manual grade overrides.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GradingService {

    public record GradingOutcome(double score, double maxScore) {
    }

    private final TestResultRepository testResultRepository;
    private final SubmissionRepository submissionRepository;
    private final AssignmentService assignmentService;
    private final AssignmentConfigParser configParser;
    private final CourseService courseService;
    private final SurefireReportParser surefireReportParser;
    private final LatePenaltyCalculator latePenaltyCalculator;

    @Transactional
    public GradingOutcome gradeAndPersist(Submission submission, AssignmentConfig config, Path workspaceDir) {
        Path normalizedWorkspace = workspaceDir.toAbsolutePath().normalize();
        Path reportsDir = normalizedWorkspace.resolve(config.tests().reportsDir()).normalize();
        if (!reportsDir.startsWith(normalizedWorkspace)) {
            throw new BusinessRuleException("Chemin de rapports Surefire invalide.");
        }

        Map<String, SurefireReportParser.ParsedTestCase> parsedTests = surefireReportParser.parseReports(reportsDir);
        List<TestResult> resultsToSave = new ArrayList<>();
        double rawScore = 0.0;

        for (AssignmentConfig.GradingRule rule : config.grading()) {
            String expectedName = rule.test().trim();
            String lookupKey = expectedName.endsWith("()")
                    ? expectedName.substring(0, expectedName.length() - 2)
                    : expectedName;

            SurefireReportParser.ParsedTestCase testCase = parsedTests.get(lookupKey);
            TestResult result = new TestResult();
            result.setSubmission(submission);
            result.setTestName(expectedName);

            if (testCase == null) {
                // Missing tests always count as failures
                result.setPassed(false);
                result.setPointsEarned(0.0);
                result.setMessage("Test absent du rapport d'exécution (considéré comme échoué).");
            } else if (!testCase.passed()) {
                result.setPassed(false);
                result.setPointsEarned(0.0);
                result.setMessage(testCase.message());
            } else {
                result.setPassed(true);
                result.setPointsEarned(rule.points());
                result.setMessage("OK");
                rawScore += rule.points();
            }
            resultsToSave.add(result);
        }

        testResultRepository.saveAll(resultsToSave);

        double maxScore = config.totalMaxScore();
        double penaltyFraction = latePenaltyCalculator.calculatePenaltyFraction(
                submission.getAssignment(), submission.getSubmittedAt());
        double finalScore = roundTwoDecimals(rawScore * (1.0 - penaltyFraction));

        return new GradingOutcome(finalScore, maxScore);
    }

    @Transactional(readOnly = true)
    public List<AssignmentResultResponse> getAssignmentResults(Long assignmentId, AuthenticatedUser currentUser) {
        assignmentService.requireOwnedAssignment(assignmentId, currentUser);
        return submissionRepository.findByAssignmentIdWithStudent(assignmentId).stream()
                .map(s -> new AssignmentResultResponse(
                        s.getId(),
                        s.getStudent().getId(),
                        s.getStudent().getEmail(),
                        s.getStudent().getFullName(),
                        s.getAttemptNumber(),
                        s.getStatus().name(),
                        s.getScore(),
                        s.getMaxScore(),
                        s.getSubmittedAt(),
                        s.getFinishedAt(),
                        s.getOverrideReason()))
                .toList();
    }

    @Transactional(readOnly = true)
    public String exportResultsCsv(Long assignmentId, AuthenticatedUser currentUser) {
        List<AssignmentResultResponse> rows = getAssignmentResults(assignmentId, currentUser);
        StringBuilder csv = new StringBuilder();
        csv.append("submission_id,student_id,student_email,attempt_number,status,score,max_score,submitted_at,finished_at,override_reason\n");
        for (AssignmentResultResponse row : rows) {
            csv.append(row.submissionId()).append(',')
                    .append(row.studentId()).append(',')
                    .append(escapeCsv(row.studentEmail())).append(',')
                    .append(row.attemptNumber()).append(',')
                    .append(escapeCsv(row.status())).append(',')
                    .append(row.score() != null ? row.score() : "").append(',')
                    .append(row.maxScore() != null ? row.maxScore() : "").append(',')
                    .append(row.submittedAt() != null ? escapeCsv(row.submittedAt().toString()) : "").append(',')
                    .append(row.finishedAt() != null ? escapeCsv(row.finishedAt().toString()) : "").append(',')
                    .append(escapeCsv(row.overrideReason()))
                    .append('\n');
        }
        return csv.toString();
    }

    @Transactional
    public SubmissionResponse overrideGrade(
            Long submissionId,
            OverrideGradeRequest request,
            AuthenticatedUser currentUser) {
        Submission submission = submissionRepository.findByIdWithDetails(submissionId)
                .orElseThrow(() -> new ResourceNotFoundException("Soumission introuvable."));

        Assignment assignment = submission.getAssignment();
        courseService.requireOwnedCourse(assignment.getCourse().getId(), currentUser);

        double maxScore = submission.getMaxScore() != null
                ? submission.getMaxScore()
                : configParser.parseAndValidate(assignment.getConfigYaml()).totalMaxScore();

        if (request.newScore() > maxScore) {
            throw new BusinessRuleException(String.format(
                    "La nouvelle note (%.2f) ne peut pas dépasser le barème maximal (%.2f).",
                    request.newScore(), maxScore));
        }

        submission.setMaxScore(maxScore);
        submission.setScore(roundTwoDecimals(request.newScore()));
        submission.setOverrideReason(request.reason().trim());
        Submission saved = submissionRepository.save(submission);

        log.info("Grade overridden [submissionId={}, newScore={}, teacherId={}]",
                submissionId, saved.getScore(), currentUser.id());

        List<TestResult> testResults = testResultRepository.findBySubmissionIdOrderByIdAsc(submissionId);
        return SubmissionResponse.from(saved, testResults);
    }

    private double roundTwoDecimals(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    private String escapeCsv(String raw) {
        if (raw == null) {
            return "";
        }
        String safe = raw;
        if (!safe.isEmpty()) {
            char first = safe.charAt(0);
            if (first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\r') {
                safe = "'" + safe;
            }
        }
        boolean needsQuotes = safe.contains(",") || safe.contains("\"") || safe.contains("\n") || safe.contains("\r");
        if (needsQuotes) {
            return "\"" + safe.replace("\"", "\"\"") + "\"";
        }
        return safe;
    }
}
