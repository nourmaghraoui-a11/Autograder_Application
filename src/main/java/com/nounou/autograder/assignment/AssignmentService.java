package com.nounou.autograder.assignment;

import com.nounou.autograder.assignment.dto.AssignmentResponse;
import com.nounou.autograder.assignment.dto.CreateAssignmentRequest;
import com.nounou.autograder.common.archive.SecureZipService;
import com.nounou.autograder.common.archive.StorageProperties;
import com.nounou.autograder.common.exception.BusinessRuleException;
import com.nounou.autograder.common.exception.InvalidArchiveException;
import com.nounou.autograder.common.exception.ResourceNotFoundException;
import com.nounou.autograder.course.Course;
import com.nounou.autograder.course.CourseService;
import com.nounou.autograder.security.AuthenticatedUser;
import com.nounou.autograder.user.Role;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

/**
 * Manages assignment creation, YAML configuration validation, hidden test archive storage, and listing.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AssignmentService {

    private final AssignmentRepository assignmentRepository;
    private final AssignmentConfigParser configParser;
    private final CourseService courseService;
    private final SecureZipService secureZipService;
    private final StorageProperties storageProperties;

    @Transactional
    public AssignmentResponse createAssignment(
            Long courseId,
            CreateAssignmentRequest metadata,
            MultipartFile configYamlFile,
            MultipartFile testsArchive,
            AuthenticatedUser currentUser) {
        Course course = courseService.requireOwnedCourse(courseId, currentUser);

        if (testsArchive == null || testsArchive.isEmpty()) {
            throw new InvalidArchiveException("L'archive ZIP des tests cachés est obligatoire.");
        }

        String rawYaml = resolveConfigYaml(metadata, configYamlFile);
        AssignmentConfig parsedConfig = configParser.parseAndValidate(rawYaml);

        Path storageRoot = Path.of(storageProperties.storage().baseDir()).toAbsolutePath().normalize();
        Path targetArchive = storageRoot.resolve("assignments")
                .resolve("course-" + courseId)
                .resolve("tests-" + UUID.randomUUID() + ".zip");

        try {
            secureZipService.validateAndStoreZip(testsArchive.getInputStream(), targetArchive);
        } catch (IOException ex) {
            throw new InvalidArchiveException("Impossible de lire l'archive des tests cachés.", ex);
        }

        try {
            Assignment assignment = new Assignment();
            assignment.setCourse(course);
            assignment.setTitle(metadata.title().trim());
            assignment.setDescription(metadata.description());
            assignment.setConfigYaml(rawYaml);
            assignment.setTestsArchivePath(targetArchive.toString());
            assignment.setDeadline(metadata.deadline());
            assignment.setMaxSubmissions(metadata.maxSubmissions() != null ? metadata.maxSubmissions() : 10);
            assignment.setLatePenaltyPerDay(metadata.latePenaltyPerDay() != null ? metadata.latePenaltyPerDay() : 0.0);

            Assignment saved = assignmentRepository.save(assignment);
            log.info("Created assignment [assignmentId={}, courseId={}]", saved.getId(), courseId);
            return AssignmentResponse.from(saved, parsedConfig.totalMaxScore(), true);
        } catch (RuntimeException ex) {
            deleteQuietly(targetArchive);
            throw ex;
        }
    }

    @Transactional(readOnly = true)
    public List<AssignmentResponse> listAssignments(Long courseId, AuthenticatedUser currentUser) {
        Course course = courseService.requireAccessibleCourse(courseId, currentUser);
        boolean includeConfig = currentUser.role() == Role.ADMIN
                || course.getTeacher().getId().equals(currentUser.id());

        return assignmentRepository.findByCourseIdOrderByCreatedAtDesc(courseId).stream()
                .map(assignment -> {
                    double maxScore = configParser.parseAndValidate(assignment.getConfigYaml()).totalMaxScore();
                    return AssignmentResponse.from(assignment, maxScore, includeConfig);
                })
                .toList();
    }

    @Transactional(readOnly = true)
    public Assignment requireAccessibleAssignment(Long assignmentId, AuthenticatedUser currentUser) {
        Assignment assignment = assignmentRepository.findByIdWithCourseAndTeacher(assignmentId)
                .orElseThrow(() -> new ResourceNotFoundException("Devoir introuvable."));
        courseService.requireAccessibleCourse(assignment.getCourse().getId(), currentUser);
        return assignment;
    }

    @Transactional(readOnly = true)
    public Assignment requireOwnedAssignment(Long assignmentId, AuthenticatedUser currentUser) {
        Assignment assignment = assignmentRepository.findByIdWithCourseAndTeacher(assignmentId)
                .orElseThrow(() -> new ResourceNotFoundException("Devoir introuvable."));
        courseService.requireOwnedCourse(assignment.getCourse().getId(), currentUser);
        return assignment;
    }

    private String resolveConfigYaml(CreateAssignmentRequest metadata, MultipartFile configYamlFile) {
        if (configYamlFile != null && !configYamlFile.isEmpty()) {
            try {
                return new String(configYamlFile.getBytes(), StandardCharsets.UTF_8);
            } catch (IOException ex) {
                throw new BusinessRuleException("Impossible de lire le fichier YAML de configuration.");
            }
        }
        if (metadata.configYaml() != null && !metadata.configYaml().isBlank()) {
            return metadata.configYaml();
        }
        throw new BusinessRuleException("La configuration YAML du devoir est obligatoire.");
    }

    private void deleteQuietly(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException ignored) {
        }
    }
}
