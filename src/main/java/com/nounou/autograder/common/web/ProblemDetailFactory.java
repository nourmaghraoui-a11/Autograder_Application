package com.nounou.autograder.common.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;

/**
 * Shared helper building consistent RFC 9457 {@link ProblemDetail} responses with {@code traceId}
 * across both MVC exception handlers and Spring Security filter handlers.
 */
public final class ProblemDetailFactory {

    private ProblemDetailFactory() {
    }

    public static ProblemDetail create(
            HttpStatus status,
            String title,
            String detail,
            HttpServletRequest request,
            String traceId) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(title);
        problem.setInstance(URI.create(request.getRequestURI()));
        problem.setProperty("traceId", traceId);
        problem.setProperty("timestamp", Instant.now());
        return problem;
    }

    public static String resolveTraceId(HttpServletRequest request) {
        String fromMdc = MDC.get(TraceIdFilter.TRACE_ID_MDC_KEY);
        if (fromMdc != null && !fromMdc.isBlank()) {
            return fromMdc;
        }
        Object fromAttr = request.getAttribute(TraceIdFilter.TRACE_ID_ATTR);
        if (fromAttr instanceof String attr && !attr.isBlank()) {
            return attr;
        }
        return UUID.randomUUID().toString();
    }

    public static void writeJsonResponse(
            HttpServletResponse response,
            ObjectMapper objectMapper,
            ProblemDetail problem) throws IOException {
        response.setStatus(problem.getStatus());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        objectMapper.writeValue(response.getWriter(), problem);
    }
}
