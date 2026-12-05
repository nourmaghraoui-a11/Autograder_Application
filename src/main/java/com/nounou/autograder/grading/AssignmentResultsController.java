package com.nounou.autograder.grading;

import com.nounou.autograder.common.config.OpenApiConfig;
import com.nounou.autograder.grading.dto.AssignmentResultResponse;
import com.nounou.autograder.grading.dto.OverrideGradeRequest;
import com.nounou.autograder.security.AuthenticatedUser;
import com.nounou.autograder.submission.dto.SubmissionResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Endpoints for assignment results tables, CSV export, and manual grade overrides.
 */
@RestController
@RequiredArgsConstructor
@Tag(name = "Grading & Results", description = "Tableau des résultats, export CSV et ajustement manuel des notes")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME)
public class AssignmentResultsController {

    private final GradingService gradingService;

    @GetMapping("/api/assignments/{assignmentId}/results")
    @PreAuthorize("hasRole('TEACHER') or hasRole('ADMIN')")
    @Operation(summary = "Consulter le tableau des résultats d'un devoir (TEACHER propriétaire)")
    public List<AssignmentResultResponse> getAssignmentResults(
            @PathVariable Long assignmentId,
            @AuthenticationPrincipal AuthenticatedUser currentUser) {
        return gradingService.getAssignmentResults(assignmentId, currentUser);
    }

    @GetMapping(value = "/api/assignments/{assignmentId}/results/export.csv", produces = "text/csv")
    @PreAuthorize("hasRole('TEACHER') or hasRole('ADMIN')")
    @Operation(summary = "Exporter les résultats d'un devoir au format CSV (TEACHER propriétaire)")
    public ResponseEntity<byte[]> exportResultsCsv(
            @PathVariable Long assignmentId,
            @AuthenticationPrincipal AuthenticatedUser currentUser) {
        String csv = gradingService.exportResultsCsv(assignmentId, currentUser);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"assignment-" + assignmentId + "-results.csv\"")
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(csv.getBytes(StandardCharsets.UTF_8));
    }

    @PostMapping("/api/submissions/{submissionId}/override-grade")
    @PreAuthorize("hasRole('TEACHER') or hasRole('ADMIN')")
    @Operation(summary = "Ajuster manuellement la note d'une soumission (TEACHER propriétaire)")
    public SubmissionResponse overrideGrade(
            @PathVariable Long submissionId,
            @Valid @RequestBody OverrideGradeRequest request,
            @AuthenticationPrincipal AuthenticatedUser currentUser) {
        return gradingService.overrideGrade(submissionId, request, currentUser);
    }
}
