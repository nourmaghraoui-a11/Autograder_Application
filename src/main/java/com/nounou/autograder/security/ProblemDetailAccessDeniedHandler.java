package com.nounou.autograder.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nounou.autograder.common.web.ProblemDetailFactory;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * Writes uniform RFC 9457 {@link ProblemDetail} JSON responses with {@code traceId} for HTTP 403 errors.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ProblemDetailAccessDeniedHandler implements AccessDeniedHandler {

    private final ObjectMapper objectMapper;

    @Override
    public void handle(
            HttpServletRequest request,
            HttpServletResponse response,
            AccessDeniedException accessDeniedException) throws IOException {
        String traceId = ProblemDetailFactory.resolveTraceId(request);
        log.warn("Forbidden access [traceId={}, path={}]: {}",
                traceId, request.getRequestURI(), accessDeniedException.getMessage());

        ProblemDetail problem = ProblemDetailFactory.create(
                HttpStatus.FORBIDDEN,
                "Accès refusé",
                "Vous n'avez pas les droits nécessaires pour accéder à cette ressource.",
                request,
                traceId);
        ProblemDetailFactory.writeJsonResponse(response, objectMapper, problem);
    }
}
