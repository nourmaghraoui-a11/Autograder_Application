package com.nounou.autograder.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nounou.autograder.common.web.ProblemDetailFactory;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * Writes uniform RFC 9457 {@link ProblemDetail} JSON responses with {@code traceId} for HTTP 401 errors.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ProblemDetailAuthenticationEntryPoint implements AuthenticationEntryPoint {

    private final ObjectMapper objectMapper;

    @Override
    public void commence(
            HttpServletRequest request,
            HttpServletResponse response,
            AuthenticationException authException) throws IOException {
        String traceId = ProblemDetailFactory.resolveTraceId(request);
        log.warn("Unauthorized access [traceId={}, path={}]: {}",
                traceId, request.getRequestURI(), authException.getMessage());

        ProblemDetail problem = ProblemDetailFactory.create(
                HttpStatus.UNAUTHORIZED,
                "Authentification requise",
                "Authentification requise ou jeton invalide.",
                request,
                traceId);
        ProblemDetailFactory.writeJsonResponse(response, objectMapper, problem);
    }
}
