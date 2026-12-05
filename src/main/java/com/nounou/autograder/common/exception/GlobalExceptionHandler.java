package com.nounou.autograder.common.exception;

import com.nounou.autograder.common.web.ProblemDetailFactory;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Centralized exception handler translating domain, validation, security, and technical errors
 * into RFC 9457 {@link ProblemDetail} responses with French user-facing messages and a traceId.
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(AutograderException.class)
    public ProblemDetail handleAutograderException(AutograderException ex, HttpServletRequest request) {
        String traceId = ProblemDetailFactory.resolveTraceId(request);
        if (ex.getStatus().is5xxServerError()) {
            log.error("Application error [traceId={}, path={}]:", traceId, request.getRequestURI(), ex);
        } else {
            log.warn("Domain error [traceId={}, status={}, path={}]: {}",
                    traceId, ex.getStatus().value(), request.getRequestURI(), ex.getMessage());
        }
        return ProblemDetailFactory.create(ex.getStatus(), ex.getTitle(), ex.getMessage(), request, traceId);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ProblemDetail handleAccessDenied(AccessDeniedException ex, HttpServletRequest request) {
        String traceId = ProblemDetailFactory.resolveTraceId(request);
        log.warn("Access denied [traceId={}, path={}]: {}", traceId, request.getRequestURI(), ex.getMessage());
        return ProblemDetailFactory.create(
                HttpStatus.FORBIDDEN,
                "Accès refusé",
                "Vous n'avez pas les droits nécessaires pour accéder à cette ressource.",
                request,
                traceId);
    }

    @ExceptionHandler(AuthenticationException.class)
    public ProblemDetail handleAuthenticationException(AuthenticationException ex, HttpServletRequest request) {
        String traceId = ProblemDetailFactory.resolveTraceId(request);
        log.warn("Authentication failed [traceId={}, path={}]: {}", traceId, request.getRequestURI(), ex.getMessage());
        return ProblemDetailFactory.create(
                HttpStatus.UNAUTHORIZED,
                "Authentification requise",
                "Authentification requise ou jeton invalide.",
                request,
                traceId);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail handleValidationException(MethodArgumentNotValidException ex, HttpServletRequest request) {
        String traceId = ProblemDetailFactory.resolveTraceId(request);
        Map<String, String> fieldErrors = new LinkedHashMap<>();
        ex.getBindingResult().getFieldErrors().forEach(error ->
                fieldErrors.putIfAbsent(error.getField(), error.getDefaultMessage()));
        ex.getBindingResult().getGlobalErrors().forEach(error ->
                fieldErrors.putIfAbsent(error.getObjectName(), error.getDefaultMessage()));

        log.warn("Validation failed [traceId={}, path={}]: {}", traceId, request.getRequestURI(), fieldErrors);
        ProblemDetail problem = ProblemDetailFactory.create(
                HttpStatus.BAD_REQUEST,
                "Erreur de validation",
                "Les données fournies ne sont pas valides.",
                request,
                traceId);
        problem.setProperty("errors", fieldErrors);
        return problem;
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ProblemDetail handleConstraintViolation(ConstraintViolationException ex, HttpServletRequest request) {
        String traceId = ProblemDetailFactory.resolveTraceId(request);
        Map<String, String> violations = new LinkedHashMap<>();
        ex.getConstraintViolations().forEach(v ->
                violations.putIfAbsent(v.getPropertyPath().toString(), v.getMessage()));

        log.warn("Constraint violation [traceId={}, path={}]: {}", traceId, request.getRequestURI(), violations);
        ProblemDetail problem = ProblemDetailFactory.create(
                HttpStatus.BAD_REQUEST,
                "Paramètres invalides",
                "Un ou plusieurs paramètres de la requête ne sont pas valides.",
                request,
                traceId);
        problem.setProperty("errors", violations);
        return problem;
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ProblemDetail handleUnreadableMessage(HttpMessageNotReadableException ex, HttpServletRequest request) {
        String traceId = ProblemDetailFactory.resolveTraceId(request);
        log.warn("Malformed request body [traceId={}, path={}]: {}", traceId, request.getRequestURI(), ex.getMessage());
        return ProblemDetailFactory.create(
                HttpStatus.BAD_REQUEST,
                "Requête illisible",
                "Le corps de la requête est invalide ou mal formé.",
                request,
                traceId);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ProblemDetail handleTypeMismatch(MethodArgumentTypeMismatchException ex, HttpServletRequest request) {
        String traceId = ProblemDetailFactory.resolveTraceId(request);
        log.warn("Parameter type mismatch [traceId={}, path={}, param={}]: {}",
                traceId, request.getRequestURI(), ex.getName(), ex.getMessage());
        return ProblemDetailFactory.create(
                HttpStatus.BAD_REQUEST,
                "Paramètre invalide",
                String.format("Le paramètre '%s' a un format invalide.", ex.getName()),
                request,
                traceId);
    }

    @ExceptionHandler({MissingServletRequestParameterException.class, MissingServletRequestPartException.class})
    public ProblemDetail handleMissingPartOrParam(Exception ex, HttpServletRequest request) {
        String traceId = ProblemDetailFactory.resolveTraceId(request);
        String name = switch (ex) {
            case MissingServletRequestParameterException p -> p.getParameterName();
            case MissingServletRequestPartException part -> part.getRequestPartName();
            default -> "inconnu";
        };
        log.warn("Missing required parameter or part [traceId={}, path={}, name={}]: {}",
                traceId, request.getRequestURI(), name, ex.getMessage());
        return ProblemDetailFactory.create(
                HttpStatus.BAD_REQUEST,
                "Paramètre manquant",
                String.format("Le paramètre ou fichier requis '%s' est manquant.", name),
                request,
                traceId);
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ProblemDetail handleMaxUploadSize(MaxUploadSizeExceededException ex, HttpServletRequest request) {
        String traceId = ProblemDetailFactory.resolveTraceId(request);
        log.warn("Upload size exceeded [traceId={}, path={}]: {}", traceId, request.getRequestURI(), ex.getMessage());
        return ProblemDetailFactory.create(
                HttpStatus.PAYLOAD_TOO_LARGE,
                "Fichier trop volumineux",
                "La taille du fichier téléversé dépasse la limite autorisée.",
                request,
                traceId);
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ProblemDetail handleMethodNotSupported(HttpRequestMethodNotSupportedException ex, HttpServletRequest request) {
        String traceId = ProblemDetailFactory.resolveTraceId(request);
        log.warn("Method not supported [traceId={}, path={}, method={}]: {}",
                traceId, request.getRequestURI(), ex.getMethod(), ex.getMessage());
        return ProblemDetailFactory.create(
                HttpStatus.METHOD_NOT_ALLOWED,
                "Méthode non autorisée",
                "La méthode HTTP utilisée n'est pas supportée pour cette ressource.",
                request,
                traceId);
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ProblemDetail handleNoResourceFound(NoResourceFoundException ex, HttpServletRequest request) {
        String traceId = ProblemDetailFactory.resolveTraceId(request);
        log.warn("Endpoint or resource not found [traceId={}, path={}]: {}",
                traceId, request.getRequestURI(), ex.getMessage());
        return ProblemDetailFactory.create(
                HttpStatus.NOT_FOUND,
                "Ressource introuvable",
                "La ressource demandée est introuvable.",
                request,
                traceId);
    }

    @ExceptionHandler(AsyncRequestNotUsableException.class)
    public void handleAsyncDisconnect(AsyncRequestNotUsableException ex, HttpServletRequest request) {
        log.debug("SSE or async client disconnected [path={}]: {}", request.getRequestURI(), ex.getMessage());
    }

    @ExceptionHandler(Exception.class)
    public ProblemDetail handleUnexpectedException(Exception ex, HttpServletRequest request) {
        String traceId = ProblemDetailFactory.resolveTraceId(request);
        log.error("Unhandled internal error [traceId={}, path={}]:", traceId, request.getRequestURI(), ex);
        return ProblemDetailFactory.create(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "Erreur interne du serveur",
                "Une erreur interne inattendue est survenue. Veuillez réessayer ou communiquer le traceId au support.",
                request,
                traceId);
    }
}
