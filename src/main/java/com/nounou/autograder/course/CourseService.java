package com.nounou.autograder.course;

import com.nounou.autograder.common.exception.ConflictException;
import com.nounou.autograder.common.exception.ForbiddenOperationException;
import com.nounou.autograder.common.exception.ResourceNotFoundException;
import com.nounou.autograder.common.exception.TooManyRequestsException;
import com.nounou.autograder.security.AuthenticatedUser;
import com.nounou.autograder.security.JoinAttemptService;
import com.nounou.autograder.user.Role;
import com.nounou.autograder.user.User;
import com.nounou.autograder.user.UserRepository;
import com.nounou.autograder.course.dto.CourseResponse;
import com.nounou.autograder.course.dto.CreateCourseRequest;
import com.nounou.autograder.course.dto.EnrollmentResponse;
import com.nounou.autograder.course.dto.JoinCourseRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.util.List;
import java.util.Locale;

/**
 * Manages courses, join code generation, student enrollments, and ownership checks.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CourseService {

    private static final String JOIN_CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final int JOIN_CODE_LENGTH = 8;
    private static final int MAX_CODE_GENERATION_ATTEMPTS = 20;

    private final SecureRandom secureRandom = new SecureRandom();
    private final CourseRepository courseRepository;
    private final EnrollmentRepository enrollmentRepository;
    private final UserRepository userRepository;
    private final JoinAttemptService joinAttemptService;

    @Transactional
    public CourseResponse createCourse(CreateCourseRequest request, AuthenticatedUser currentUser) {
        if (currentUser.role() != Role.TEACHER && currentUser.role() != Role.ADMIN) {
            throw new ForbiddenOperationException("Seul un enseignant peut créer un cours.");
        }

        User teacher = userRepository.findById(currentUser.id())
                .orElseThrow(() -> new ResourceNotFoundException("Utilisateur introuvable."));

        Course course = new Course();
        course.setName(request.name().trim());
        course.setJoinCode(generateUniqueJoinCode());
        course.setTeacher(teacher);

        Course saved = courseRepository.save(course);
        log.info("Created course [courseId={}, teacherId={}]", saved.getId(), teacher.getId());
        return CourseResponse.from(saved, true);
    }

    @Transactional
    public EnrollmentResponse joinCourse(JoinCourseRequest request, AuthenticatedUser currentUser) {
        if (currentUser.role() != Role.STUDENT) {
            throw new ForbiddenOperationException("Seul un étudiant peut rejoindre un cours avec un code.");
        }

        if (joinAttemptService.isBlocked(currentUser.id())) {
            log.warn("Course join blocked due to rate limit [studentId={}]", currentUser.id());
            throw new TooManyRequestsException(
                    "Trop de tentatives d'inscription avec un code invalide. Veuillez réessayer plus tard.");
        }

        String normalizedCode = request.joinCode().trim().toUpperCase(Locale.ROOT);
        Course course = courseRepository.findByJoinCode(normalizedCode).orElse(null);
        if (course == null) {
            joinAttemptService.recordFailure(currentUser.id());
            throw new ResourceNotFoundException("Code d'inscription invalide.");
        }

        joinAttemptService.recordSuccess(currentUser.id());

        if (enrollmentRepository.existsByCourseIdAndStudentId(course.getId(), currentUser.id())) {
            throw new ConflictException("Vous êtes déjà inscrit à ce cours.");
        }

        User student = userRepository.findById(currentUser.id())
                .orElseThrow(() -> new ResourceNotFoundException("Utilisateur introuvable."));

        Enrollment enrollment = new Enrollment();
        enrollment.setCourse(course);
        enrollment.setStudent(student);
        Enrollment saved = enrollmentRepository.save(enrollment);

        log.info("Student enrolled in course [courseId={}, studentId={}]", course.getId(), student.getId());
        return EnrollmentResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public List<CourseResponse> listCourses(AuthenticatedUser currentUser) {
        return switch (currentUser.role()) {
            case TEACHER -> courseRepository.findByTeacherIdWithTeacher(currentUser.id()).stream()
                    .map(course -> CourseResponse.from(course, true))
                    .toList();
            case STUDENT -> courseRepository.findEnrolledCoursesByStudentId(currentUser.id()).stream()
                    .map(course -> CourseResponse.from(course, false))
                    .toList();
            case ADMIN -> courseRepository.findAllWithTeacher().stream()
                    .map(course -> CourseResponse.from(course, true))
                    .toList();
        };
    }

    @Transactional(readOnly = true)
    public CourseResponse getCourse(Long courseId, AuthenticatedUser currentUser) {
        Course course = requireAccessibleCourse(courseId, currentUser);
        boolean canSeeJoinCode = currentUser.role() == Role.ADMIN
                || course.getTeacher().getId().equals(currentUser.id());
        return CourseResponse.from(course, canSeeJoinCode);
    }

    /**
     * Verifies that the authenticated user is either an ADMIN or the owning TEACHER of the course.
     */
    @Transactional(readOnly = true)
    public Course requireOwnedCourse(Long courseId, AuthenticatedUser currentUser) {
        Course course = courseRepository.findByIdWithTeacher(courseId)
                .orElseThrow(() -> new ResourceNotFoundException("Cours introuvable."));

        if (currentUser.role() == Role.ADMIN) {
            return course;
        }
        if (currentUser.role() == Role.TEACHER && course.getTeacher().getId().equals(currentUser.id())) {
            return course;
        }
        throw new ForbiddenOperationException("Vous n'êtes pas autorisé à gérer ce cours.");
    }

    /**
     * Verifies that the authenticated user can view the course (ADMIN, owning TEACHER, or enrolled STUDENT).
     */
    @Transactional(readOnly = true)
    public Course requireAccessibleCourse(Long courseId, AuthenticatedUser currentUser) {
        Course course = courseRepository.findByIdWithTeacher(courseId)
                .orElseThrow(() -> new ResourceNotFoundException("Cours introuvable."));

        if (currentUser.role() == Role.ADMIN) {
            return course;
        }
        if (currentUser.role() == Role.TEACHER && course.getTeacher().getId().equals(currentUser.id())) {
            return course;
        }
        if (currentUser.role() == Role.STUDENT
                && enrollmentRepository.existsByCourseIdAndStudentId(courseId, currentUser.id())) {
            return course;
        }
        throw new ForbiddenOperationException("Vous n'avez pas accès à ce cours.");
    }

    private String generateUniqueJoinCode() {
        for (int attempt = 0; attempt < MAX_CODE_GENERATION_ATTEMPTS; attempt++) {
            StringBuilder sb = new StringBuilder(JOIN_CODE_LENGTH);
            for (int i = 0; i < JOIN_CODE_LENGTH; i++) {
                int idx = secureRandom.nextInt(JOIN_CODE_ALPHABET.length());
                sb.append(JOIN_CODE_ALPHABET.charAt(idx));
            }
            String candidate = sb.toString();
            if (!courseRepository.existsByJoinCode(candidate)) {
                return candidate;
            }
        }
        throw new IllegalStateException("Unable to generate a unique course join code.");
    }
}
