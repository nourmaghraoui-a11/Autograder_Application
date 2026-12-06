package com.nounou.autograder.course;

import com.nounou.autograder.common.config.OpenApiConfig;
import com.nounou.autograder.course.dto.CourseResponse;
import com.nounou.autograder.course.dto.CreateCourseRequest;
import com.nounou.autograder.course.dto.EnrollmentResponse;
import com.nounou.autograder.course.dto.JoinCourseRequest;
import com.nounou.autograder.security.AuthenticatedUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Course management and student enrollment endpoints.
 */
@RestController
@RequestMapping("/api/courses")
@RequiredArgsConstructor
@Tag(name = "Courses", description = "Gestion des cours et inscriptions")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME)
public class CourseController {

    private final CourseService courseService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('TEACHER', 'ADMIN')")
    @Operation(summary = "Créer un nouveau cours (TEACHER ou ADMIN)")
    public CourseResponse createCourse(
            @Valid @RequestBody CreateCourseRequest request,
            @AuthenticationPrincipal AuthenticatedUser currentUser) {
        return courseService.createCourse(request, currentUser);
    }

    @PostMapping("/join")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('STUDENT')")
    @Operation(summary = "Rejoindre un cours avec un code d'inscription (STUDENT)")
    public EnrollmentResponse joinCourse(
            @Valid @RequestBody JoinCourseRequest request,
            @AuthenticationPrincipal AuthenticatedUser currentUser) {
        return courseService.joinCourse(request, currentUser);
    }

    @GetMapping
    @Operation(summary = "Lister les cours accessibles à l'utilisateur authentifié")
    public List<CourseResponse> listCourses(@AuthenticationPrincipal AuthenticatedUser currentUser) {
        return courseService.listCourses(currentUser);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Consulter le détail d'un cours (propriétaire, étudiant inscrit ou ADMIN)")
    public CourseResponse getCourse(
            @PathVariable Long id,
            @AuthenticationPrincipal AuthenticatedUser currentUser) {
        return courseService.getCourse(id, currentUser);
    }
}
