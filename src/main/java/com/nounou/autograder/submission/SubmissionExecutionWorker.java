package com.nounou.autograder.submission;

import com.nounou.autograder.assignment.Assignment;
import com.nounou.autograder.assignment.AssignmentConfig;
import com.nounou.autograder.assignment.AssignmentConfigParser;
import com.nounou.autograder.common.archive.SecureZipService;
import com.nounou.autograder.common.archive.StorageProperties;
import com.nounou.autograder.execution.ExecutionRequest;
import com.nounou.autograder.execution.ExecutionResult;
import com.nounou.autograder.execution.ExecutionStatus;
import com.nounou.autograder.execution.SandboxRunner;
import com.nounou.autograder.grading.GradingService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Executes queued submissions asynchronously on the bounded {@code gradingExecutor} pool,
 * isolates workspaces, streams and persists execution logs, runs grading, and always cleans up.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SubmissionExecutionWorker {

    private final SubmissionRepository submissionRepository;
    private final ExecutionLogRepository executionLogRepository;
    private final AssignmentConfigParser configParser;
    private final SecureZipService secureZipService;
    private final StorageProperties storageProperties;
    private final SandboxRunner sandboxRunner;
    private final GradingService gradingService;
    private final SseLogBroker sseLogBroker;
    private final PlatformTransactionManager transactionManager;

    @Async("gradingExecutor")
    public void executeAsync(Long submissionId) {
        Path workspaceDir = null;
        SubmissionStatus finalStatus = SubmissionStatus.ERROR;

        try {
            Submission submission = markRunningAndLoad(submissionId);
            if (submission == null) {
                return;
            }

            Assignment assignment = submission.getAssignment();
            AssignmentConfig config = configParser.parseAndValidate(assignment.getConfigYaml());

            Path workspaceBase = Path.of(storageProperties.workspace().baseDir()).toAbsolutePath().normalize();
            Files.createDirectories(workspaceBase);
            workspaceDir = workspaceBase.resolve("sub-" + submissionId + "-" + UUID.randomUUID());

            // 1. Extract student submission securely
            secureZipService.extractSecurely(Path.of(submission.getArchivePath()), workspaceDir);
            // 2. Remove student-supplied tests, build outputs, and Maven wrapper/config so hidden tests and Surefire reports cannot be spoofed
            sanitizeStudentWorkspace(workspaceDir, config);
            // 3. Extract teacher's hidden tests archive (authoritative tests and pom.xml)
            secureZipService.extractSecurely(Path.of(assignment.getTestsArchivePath()), workspaceDir);

            AtomicInteger lineCounter = new AtomicInteger(0);
            ExecutionRequest execRequest = new ExecutionRequest(
                    submissionId,
                    workspaceDir,
                    config,
                    line -> persistAndBroadcastLog(submissionId, lineCounter.incrementAndGet(), line));

            ExecutionResult result = sandboxRunner.execute(execRequest);

            if (result.status() == ExecutionStatus.TIMEOUT) {
                finalStatus = SubmissionStatus.TIMEOUT;
                updateTerminalState(submissionId, SubmissionStatus.TIMEOUT, 0.0, config.totalMaxScore());
            } else if (result.status() == ExecutionStatus.ERROR) {
                finalStatus = SubmissionStatus.ERROR;
                if (result.errorMessage() != null && !result.errorMessage().isBlank()) {
                    persistAndBroadcastLog(submissionId, lineCounter.incrementAndGet(), "[ERROR] " + result.errorMessage());
                }
                updateTerminalState(submissionId, SubmissionStatus.ERROR, null, config.totalMaxScore());
            } else {
                GradingService.GradingOutcome outcome = gradeInTransaction(submissionId, config, workspaceDir);
                finalStatus = SubmissionStatus.GRADED;
                updateTerminalState(submissionId, SubmissionStatus.GRADED, outcome.score(), outcome.maxScore());
            }
        } catch (Exception ex) {
            log.error("Submission execution failed unexpectedly [submissionId={}]:", submissionId, ex);
            finalStatus = SubmissionStatus.ERROR;
            try {
                updateTerminalState(submissionId, SubmissionStatus.ERROR, null, null);
            } catch (Exception nested) {
                log.error("Failed to mark submission {} as ERROR:", submissionId, nested);
            }
        } finally {
            SecureZipService.deleteRecursivelyQuietly(workspaceDir);
            sseLogBroker.publishCompletion(submissionId, finalStatus);
        }
    }

    private void sanitizeStudentWorkspace(Path workspaceDir, AssignmentConfig config) {
        SecureZipService.deleteRecursivelyQuietly(workspaceDir.resolve("src").resolve("test"));
        SecureZipService.deleteRecursivelyQuietly(workspaceDir.resolve("target"));
        SecureZipService.deleteRecursivelyQuietly(workspaceDir.resolve(".mvn"));
        try {
            Files.deleteIfExists(workspaceDir.resolve("mvnw"));
            Files.deleteIfExists(workspaceDir.resolve("mvnw.cmd"));
        } catch (Exception ignored) {
        }
        if (config.tests() != null && config.tests().reportsDir() != null) {
            Path normalizedRoot = workspaceDir.toAbsolutePath().normalize();
            Path reportsPath = normalizedRoot.resolve(config.tests().reportsDir()).normalize();
            if (reportsPath.startsWith(normalizedRoot) && !reportsPath.equals(normalizedRoot)) {
                SecureZipService.deleteRecursivelyQuietly(reportsPath);
            }
        }
    }

    private Submission markRunningAndLoad(Long submissionId) {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        return tx.execute(status -> {
            Submission submission = submissionRepository.findByIdWithDetails(submissionId).orElse(null);
            if (submission == null) {
                return null;
            }
            submission.setStatus(SubmissionStatus.RUNNING);
            // Touch assignment fields needed after transaction closes
            submission.getAssignment().getConfigYaml();
            submission.getAssignment().getTestsArchivePath();
            return submissionRepository.save(submission);
        });
    }

    private void persistAndBroadcastLog(Long submissionId, int lineNumber, String content) {
        Instant now = Instant.now();
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        tx.executeWithoutResult(status -> {
            ExecutionLog entry = new ExecutionLog();
            entry.setSubmission(submissionRepository.getReferenceById(submissionId));
            entry.setLineNumber(lineNumber);
            entry.setContent(content);
            entry.setTimestamp(now);
            executionLogRepository.save(entry);
        });
        sseLogBroker.publishLine(submissionId, lineNumber, content, now);
    }

    private GradingService.GradingOutcome gradeInTransaction(
            Long submissionId, AssignmentConfig config, Path workspaceDir) {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        return tx.execute(status -> {
            Submission submission = submissionRepository.findByIdWithDetails(submissionId)
                    .orElseThrow();
            return gradingService.gradeAndPersist(submission, config, workspaceDir);
        });
    }

    private void updateTerminalState(
            Long submissionId,
            SubmissionStatus terminalStatus,
            Double score,
            Double maxScore) {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.executeWithoutResult(status -> submissionRepository.findById(submissionId).ifPresent(sub -> {
            sub.setStatus(terminalStatus);
            if (score != null) {
                sub.setScore(score);
            }
            if (maxScore != null) {
                sub.setMaxScore(maxScore);
            }
            sub.setFinishedAt(Instant.now());
            submissionRepository.save(sub);
        }));
    }
}
