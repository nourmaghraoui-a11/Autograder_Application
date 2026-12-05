package com.nounou.autograder.submission;

import com.nounou.autograder.common.config.OpenApiConfig;
import com.nounou.autograder.security.AuthenticatedUser;
import com.nounou.autograder.submission.dto.SubmissionAcceptedResponse;
import com.nounou.autograder.submission.dto.SubmissionResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Student code submission, status inspection, and SSE live log streaming endpoints.
 */
@RestController
@RequiredArgsConstructor
@Tag(name = "Submissions", description = "Soumissions de code étudiant et flux de logs SSE")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME)
public class SubmissionController {

    private final SubmissionService submissionService;

    @PostMapping(value = "/api/assignments/{assignmentId}/submissions", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.ACCEPTED)
    @PreAuthorize("hasRole('STUDENT')")
    @Operation(summary = "Soumettre une archive ZIP pour correction asynchrone (202 Accepted)")
    public SubmissionAcceptedResponse submit(
            @PathVariable Long assignmentId,
            @RequestPart("archive") MultipartFile archive,
            @AuthenticationPrincipal AuthenticatedUser currentUser) {
        return submissionService.submit(assignmentId, archive, currentUser);
    }

    @GetMapping("/api/submissions/{submissionId}")
    @Operation(summary = "Consulter le statut, la note et le détail par test d'une soumission")
    public SubmissionResponse getSubmission(
            @PathVariable Long submissionId,
            @AuthenticationPrincipal AuthenticatedUser currentUser) {
        return submissionService.getSubmission(submissionId, currentUser);
    }

    @GetMapping(value = "/api/submissions/{submissionId}/logs/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @Operation(summary = "Diffuser en temps réel les logs d'exécution via SSE (supporte Last-Event-ID)")
    public SseEmitter streamLogs(
            @PathVariable Long submissionId,
            @RequestHeader(value = "Last-Event-ID", required = false) String lastEventIdHeader,
            @RequestParam(value = "lastEventId", required = false) Integer lastEventIdParam,
            @AuthenticationPrincipal AuthenticatedUser currentUser) {
        int lastEventId = parseLastEventId(lastEventIdHeader, lastEventIdParam);
        return submissionService.streamLogs(submissionId, lastEventId, currentUser);
    }

    private int parseLastEventId(String header, Integer param) {
        if (header != null && !header.isBlank()) {
            try {
                return Math.max(0, Integer.parseInt(header.trim()));
            } catch (NumberFormatException ignored) {
            }
        }
        return param != null ? Math.max(0, param) : 0;
    }
}
