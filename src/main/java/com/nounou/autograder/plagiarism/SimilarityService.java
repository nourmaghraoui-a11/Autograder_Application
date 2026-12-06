package com.nounou.autograder.plagiarism;

import com.nounou.autograder.assignment.Assignment;
import com.nounou.autograder.assignment.AssignmentService;
import com.nounou.autograder.common.archive.SecureZipService;
import com.nounou.autograder.plagiarism.dto.PlagiarismMatchResponse;
import com.nounou.autograder.security.AuthenticatedUser;
import com.nounou.autograder.submission.Submission;
import com.nounou.autograder.submission.SubmissionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import java.util.concurrent.ConcurrentHashMap;

/**
 * Computes n-gram Jaccard similarity across the latest student submissions of an assignment.
 */
@Service
@RequiredArgsConstructor
public class SimilarityService {

    static final int DEFAULT_NGRAM_SIZE = 5;

    private final ConcurrentHashMap<Long, Object> assignmentLocks = new ConcurrentHashMap<>();
    private final AssignmentService assignmentService;
    private final SubmissionRepository submissionRepository;
    private final PlagiarismMatchRepository plagiarismMatchRepository;
    private final SecureZipService secureZipService;
    private final CodeNormalizer codeNormalizer;

    @Transactional
    public List<PlagiarismMatchResponse> analyzeAssignment(Long assignmentId, AuthenticatedUser currentUser) {
        Object lock = assignmentLocks.computeIfAbsent(assignmentId, id -> new Object());
        synchronized (lock) {
            return analyzeAssignmentInternal(assignmentId, currentUser);
        }
    }

    private List<PlagiarismMatchResponse> analyzeAssignmentInternal(Long assignmentId, AuthenticatedUser currentUser) {
        Assignment assignment = assignmentService.requireOwnedAssignment(assignmentId, currentUser);
        List<Submission> latestPerStudent = selectLatestSubmissionPerStudent(
                submissionRepository.findByAssignmentIdWithStudent(assignmentId));

        Map<Long, Set<String>> shingleBySubmissionId = new LinkedHashMap<>();
        for (Submission submission : latestPerStudent) {
            Path zipPath = Path.of(submission.getArchivePath());
            if (!Files.isRegularFile(zipPath)) {
                shingleBySubmissionId.put(submission.getId(), Set.of());
                continue;
            }
            Map<String, String> javaFiles = secureZipService.readTextFiles(zipPath, ".java");
            String combinedSource = javaFiles.entrySet().stream()
                    .filter(e -> !isTestSourcePath(e.getKey()))
                    .sorted(Map.Entry.comparingByKey())
                    .map(Map.Entry::getValue)
                    .reduce("", (a, b) -> a + "\n" + b);

            List<String> tokens = codeNormalizer.normalizeToTokens(combinedSource);
            shingleBySubmissionId.put(submission.getId(), extractNGrams(tokens, DEFAULT_NGRAM_SIZE));
        }

        plagiarismMatchRepository.deleteByAssignmentId(assignmentId);
        plagiarismMatchRepository.flush();

        Instant now = Instant.now();
        List<PlagiarismMatch> matchesToSave = new ArrayList<>();
        for (int i = 0; i < latestPerStudent.size(); i++) {
            for (int j = i + 1; j < latestPerStudent.size(); j++) {
                Submission first = latestPerStudent.get(i);
                Submission second = latestPerStudent.get(j);
                Submission subA = first.getId() < second.getId() ? first : second;
                Submission subB = first.getId() < second.getId() ? second : first;

                double similarity = roundFourDecimals(jaccardSimilarity(
                        shingleBySubmissionId.getOrDefault(subA.getId(), Set.of()),
                        shingleBySubmissionId.getOrDefault(subB.getId(), Set.of())));

                PlagiarismMatch match = new PlagiarismMatch();
                match.setAssignment(assignment);
                match.setSubmissionA(subA);
                match.setSubmissionB(subB);
                match.setSimilarityScore(similarity);
                match.setComputedAt(now);
                matchesToSave.add(match);
            }
        }

        List<PlagiarismMatch> saved = plagiarismMatchRepository.saveAll(matchesToSave);
        return saved.stream()
                .sorted(Comparator.comparingDouble(PlagiarismMatch::getSimilarityScore).reversed())
                .map(m -> new PlagiarismMatchResponse(
                        m.getSubmissionA().getId(),
                        m.getSubmissionA().getStudent().getId(),
                        m.getSubmissionA().getStudent().getEmail(),
                        m.getSubmissionA().getStudent().getFullName(),
                        m.getSubmissionB().getId(),
                        m.getSubmissionB().getStudent().getId(),
                        m.getSubmissionB().getStudent().getEmail(),
                        m.getSubmissionB().getStudent().getFullName(),
                        m.getSimilarityScore(),
                        m.getComputedAt()))
                .toList();
    }

    public Set<String> extractNGrams(List<String> tokens, int n) {
        if (tokens == null || tokens.isEmpty()) {
            return Set.of();
        }
        Set<String> ngrams = new HashSet<>();
        if (tokens.size() < n) {
            ngrams.add(String.join(" ", tokens));
            return ngrams;
        }
        for (int i = 0; i <= tokens.size() - n; i++) {
            ngrams.add(String.join(" ", tokens.subList(i, i + n)));
        }
        return ngrams;
    }

    public double jaccardSimilarity(Set<String> a, Set<String> b) {
        if ((a == null || a.isEmpty()) && (b == null || b.isEmpty())) {
            return 0.0;
        }
        if (a == null || a.isEmpty() || b == null || b.isEmpty()) {
            return 0.0;
        }
        Set<String> intersection = new HashSet<>(a);
        intersection.retainAll(b);

        Set<String> union = new HashSet<>(a);
        union.addAll(b);

        return union.isEmpty() ? 0.0 : (double) intersection.size() / (double) union.size();
    }

    private List<Submission> selectLatestSubmissionPerStudent(List<Submission> all) {
        Map<Long, Submission> latestByStudent = new LinkedHashMap<>();
        for (Submission submission : all) {
            latestByStudent.merge(submission.getStudent().getId(), submission, (existing, candidate) ->
                    candidate.getAttemptNumber() > existing.getAttemptNumber() ? candidate : existing);
        }
        return new ArrayList<>(latestByStudent.values());
    }

    private boolean isTestSourcePath(String entryName) {
        if (entryName == null) {
            return false;
        }
        String normalized = entryName.replace('\\', '/');
        while (normalized.startsWith("./")) {
            normalized = normalized.substring(2);
        }
        return normalized.toLowerCase(java.util.Locale.ROOT).startsWith("src/test/");
    }

    private double roundFourDecimals(double value) {
        return Math.round(value * 10_000.0) / 10_000.0;
    }
}
