package com.nounou.autograder.assignment;

import com.nounou.autograder.assignment.dto.AssignmentResponse;
import com.nounou.autograder.assignment.dto.CreateAssignmentRequest;
import com.nounou.autograder.common.config.OpenApiConfig;
import com.nounou.autograder.security.AuthenticatedUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/**
 * Assignment publishing and listing endpoints scoped by course.
 */
@RestController
@RequestMapping("/api/courses/{courseId}/assignments")
@RequiredArgsConstructor
@Tag(name = "Assignments", description = "Publication et consultation des devoirs")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME)
public class AssignmentController {

    private final AssignmentService assignmentService;

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('TEACHER', 'ADMIN')")
    @Operation(summary = "Publier un devoir avec sa configuration YAML et son archive ZIP de tests cachés")
    public AssignmentResponse createAssignment(
            @PathVariable Long courseId,
            @RequestPart("metadata") @Valid CreateAssignmentRequest metadata,
            @RequestPart(value = "configYaml", required = false) MultipartFile configYaml,
            @RequestPart("testsArchive") MultipartFile testsArchive,
            @AuthenticationPrincipal AuthenticatedUser currentUser) {
        return assignmentService.createAssignment(courseId, metadata, configYaml, testsArchive, currentUser);
    }

    @GetMapping
    @Operation(summary = "Lister les devoirs d'un cours")
    public List<AssignmentResponse> listAssignments(
            @PathVariable Long courseId,
            @AuthenticationPrincipal AuthenticatedUser currentUser) {
        return assignmentService.listAssignments(courseId, currentUser);
    }
}
