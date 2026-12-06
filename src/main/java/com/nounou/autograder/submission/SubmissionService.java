package com.nounou.autograder.submission;

import com.nounou.autograder.assignment.Assignment;
import com.nounou.autograder.assignment.AssignmentService;
import com.nounou.autograder.common.archive.SecureZipService;
import com.nounou.autograder.common.archive.StorageProperties;
import com.nounou.autograder.common.exception.BusinessRuleException;
import com.nounou.autograder.common.exception.ConflictException;
import com.nounou.autograder.common.exception.ForbiddenOperationException;
import com.nounou.autograder.common.exception.InvalidArchiveException;
import com.nounou.autograder.common.exception.ResourceNotFoundException;
import com.nounou.autograder.grading.LatePenaltyCalculator;
import com.nounou.autograder.grading.TestResult;
import com.nounou.autograder.grading.TestResultRepository;
import com.nounou.autograder.security.AuthenticatedUser;
import com.nounou.autograder.submission.dto.SubmissionAcceptedResponse;
import com.nounou.autograder.submission.dto.SubmissionResponse;
import com.nounou.autograder.user.Role;
import com.nounou.autograder.user.User;
import com.nounou.autograder.user.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Manages student code submissions, concurrency/limit rules, access control, and SSE log streaming.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SubmissionService {

    private static final List<SubmissionStatus> ACTIVE_STATUSES =
            List.of(SubmissionStatus.QUEUED, SubmissionStatus.RUNNING);

    private final SubmissionRepository submissionRepository;
    private final ExecutionLogRepository executionLogRepository;
    private final TestResultRepository testResultRepository;
    private final AssignmentService assignmentService;
    private final UserRepository userRepository;
    private final SecureZipService secureZipService;
    private final StorageProperties storageProperties;
    private final LatePenaltyCalculator latePenaltyCalculator;
    private final SubmissionExecutionWorker executionWorker;
    private final SseLogBroker sseLogBroker;

    @Transactional
    public SubmissionAcceptedResponse submit(
            Long assignmentId,
            MultipartFile archive,
            AuthenticatedUser currentUser) {
        if (currentUser.role() != Role.STUDENT) {
            throw new ForbiddenOperationException("Seul un étudiant inscrit peut soumettre un devoir.");
        }
        if (archive == null || archive.isEmpty()) {
            throw new InvalidArchiveException("L'archive ZIP du code étudiant est obligatoire.");
        }

        Assignment assignment = assignmentService.requireAccessibleAssignment(assignmentId, currentUser);
        Instant now = Instant.now();

        if (latePenaltyCalculator.isSubmissionRejected(assignment, now)) {
            throw new BusinessRuleException("La date limite de soumission pour ce devoir est dépassée.");
        }

        int existingCount = submissionRepository.countByAssignmentIdAndStudentId(assignmentId, currentUser.id());
        if (existingCount >= assignment.getMaxSubmissions()) {
            throw new BusinessRuleException(String.format(
                    "Vous avez atteint le nombre maximal de soumissions autorisé (%d).",
                    assignment.getMaxSubmissions()));
        }

        if (submissionRepository.existsByAssignmentIdAndStudentIdAndStatusIn(
                assignmentId, currentUser.id(), ACTIVE_STATUSES)) {
            throw new ConflictException(
                    "Une soumission est déjà en cours de correction pour ce devoir. Veuillez patienter.");
        }

        User student = userRepository.findById(currentUser.id())
                .orElseThrow(() -> new ResourceNotFoundException("Utilisateur introuvable."));

        Path storageRoot = Path.of(storageProperties.storage().baseDir()).toAbsolutePath().normalize();
        Path destinationZip = storageRoot.resolve("submissions")
                .resolve("assignment-" + assignmentId)
                .resolve("student-" + currentUser.id())
                .resolve("sub-" + UUID.randomUUID() + ".zip");

        try {
            secureZipService.validateAndStoreZip(archive.getInputStream(), destinationZip);
        } catch (IOException ex) {
            throw new InvalidArchiveException("Impossible de lire l'archive ZIP soumise.", ex);
        }

        Submission submission = new Submission();
        submission.setAssignment(assignment);
        submission.setStudent(student);
        submission.setAttemptNumber(existingCount + 1);
        submission.setStatus(SubmissionStatus.QUEUED);
        submission.setSubmittedAt(now);
        submission.setArchivePath(destinationZip.toString());

        Submission saved;
        try {
            saved = submissionRepository.saveAndFlush(submission);
        } catch (DataIntegrityViolationException ex) {
            deleteQuietly(destinationZip);
            throw new ConflictException(
                    "Une soumission est déjà en cours de correction pour ce devoir. Veuillez patienter.");
        } catch (RuntimeException ex) {
            deleteQuietly(destinationZip);
            throw ex;
        }

        Long savedId = saved.getId();
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    executionWorker.executeAsync(savedId);
                }

                @Override
                public void afterCompletion(int status) {
                    if (status != STATUS_COMMITTED) {
                        deleteQuietly(destinationZip);
                    }
                }
            });
        } else {
            executionWorker.executeAsync(savedId);
        }

        log.info("Queued submission [submissionId={}, assignmentId={}, studentId={}, attempt={}]",
                savedId, assignmentId, currentUser.id(), saved.getAttemptNumber());
        return SubmissionAcceptedResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public SubmissionResponse getSubmission(Long submissionId, AuthenticatedUser currentUser) {
        Submission submission = requireAccessibleSubmission(submissionId, currentUser);
        List<TestResult> results = testResultRepository.findBySubmissionIdOrderByIdAsc(submissionId);
        return SubmissionResponse.from(submission, results);
    }

    public SseEmitter streamLogs(Long submissionId, int lastEventId, AuthenticatedUser currentUser) {
        requireAccessibleSubmission(submissionId, currentUser);
        return sseLogBroker.subscribe(submissionId, lastEventId, () -> {
            Submission fresh = submissionRepository.findById(submissionId)
                    .orElseThrow(() -> new ResourceNotFoundException("Soumission introuvable."));
            List<ExecutionLog> backlog = executionLogRepository
                    .findBySubmissionIdAndLineNumberGreaterThanOrderByLineNumberAsc(submissionId, lastEventId);
            return new SseLogBroker.BacklogSnapshot(fresh.getStatus(), backlog);
        });
    }

    private Submission requireAccessibleSubmission(Long submissionId, AuthenticatedUser currentUser) {
        Submission submission = submissionRepository.findByIdWithDetails(submissionId)
                .orElseThrow(() -> new ResourceNotFoundException("Soumission introuvable."));

        if (currentUser.role() == Role.ADMIN) {
            return submission;
        }
        if (currentUser.role() == Role.TEACHER
                && submission.getAssignment().getCourse().getTeacher().getId().equals(currentUser.id())) {
            return submission;
        }
        if (currentUser.role() == Role.STUDENT
                && submission.getStudent().getId().equals(currentUser.id())) {
            return submission;
        }
        throw new ForbiddenOperationException("Vous n'avez pas accès à cette soumission.");
    }

    private void deleteQuietly(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException ignored) {
        }
    }
}
