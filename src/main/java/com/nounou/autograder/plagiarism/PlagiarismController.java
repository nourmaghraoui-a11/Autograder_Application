package com.nounou.autograder.plagiarism;

import com.nounou.autograder.common.config.OpenApiConfig;
import com.nounou.autograder.plagiarism.dto.PlagiarismMatchResponse;
import com.nounou.autograder.security.AuthenticatedUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Plagiarism detection endpoint for assignment owners.
 */
@RestController
@RequestMapping("/api/assignments/{assignmentId}/plagiarism")
@RequiredArgsConstructor
@Tag(name = "Plagiarism", description = "Analyse de similarité entre soumissions")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME)
public class PlagiarismController {

    private final SimilarityService similarityService;

    @GetMapping
    @PreAuthorize("hasRole('TEACHER') or hasRole('ADMIN')")
    @Operation(summary = "Calculer et consulter les scores de similarité (Jaccard sur n-grammes) entre soumissions")
    public List<PlagiarismMatchResponse> checkPlagiarism(
            @PathVariable Long assignmentId,
            @AuthenticationPrincipal AuthenticatedUser currentUser) {
        return similarityService.analyzeAssignment(assignmentId, currentUser);
    }
}
