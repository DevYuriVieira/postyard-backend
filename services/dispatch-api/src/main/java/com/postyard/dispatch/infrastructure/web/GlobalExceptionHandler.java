package com.postyard.dispatch.infrastructure.web;

import com.postyard.dispatch.domain.exception.IdempotencyKeyPayloadMismatchException;
import com.postyard.dispatch.domain.exception.InvalidReplayStateException;
import com.postyard.dispatch.domain.exception.MessageNotFoundException;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;

import java.net.URI;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(MessageNotFoundException.class)
    public ProblemDetail handleNotFound(MessageNotFoundException ex, HttpServletRequest request) {
        return buildProblem(HttpStatus.NOT_FOUND, "urn:postyard:error:message-not-found", "Message Not Found", ex.getMessage(), request);
    }

    @ExceptionHandler(InvalidReplayStateException.class)
    public ProblemDetail handleInvalidReplayState(InvalidReplayStateException ex, HttpServletRequest request) {
        ProblemDetail detail = buildProblem(
                HttpStatus.CONFLICT,
                "urn:postyard:error:invalid-replay-state",
                "Invalid Replay State",
                ex.getMessage(),
                request
        );
        detail.setProperty("currentStatus", ex.getCurrentStatus().name());
        return detail;
    }

    @ExceptionHandler(IdempotencyKeyPayloadMismatchException.class)
    public ProblemDetail handleIdempotencyPayloadMismatch(
            IdempotencyKeyPayloadMismatchException ex,
            HttpServletRequest request
    ) {
        ProblemDetail detail = buildProblem(
                HttpStatus.UNPROCESSABLE_CONTENT,
                "urn:postyard:error:idempotency-key-payload-mismatch",
                "Idempotency Key Payload Mismatch",
                ex.getMessage(),
                request
        );
        detail.setProperty("idempotencyKey", ex.getIdempotencyKey());
        return detail;
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail handleValidation(MethodArgumentNotValidException ex, HttpServletRequest request) {
        ProblemDetail detail = buildProblem(
                HttpStatus.BAD_REQUEST,
                "urn:postyard:error:validation-failed",
                "Validation Failed",
                "One or more request fields failed validation.",
                request
        );
        Map<String, String> fieldErrors = new LinkedHashMap<>();
        for (FieldError error : ex.getBindingResult().getFieldErrors()) {
            fieldErrors.put(error.getField(), error.getDefaultMessage());
        }
        detail.setProperty("errors", fieldErrors);
        return detail;
    }

    @ExceptionHandler({
            HttpMessageNotReadableException.class,
            MethodArgumentTypeMismatchException.class,
            IllegalArgumentException.class
    })
    public ProblemDetail handleBadRequest(Exception ex, HttpServletRequest request) {
        return buildProblem(
                HttpStatus.BAD_REQUEST,
                "urn:postyard:error:bad-request",
                "Bad Request",
                ex.getMessage(),
                request
        );
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ProblemDetail handleConflict(DataIntegrityViolationException ex, HttpServletRequest request) {
        return buildProblem(
                HttpStatus.CONFLICT,
                "urn:postyard:error:conflict",
                "Resource Conflict",
                "The request conflicted with an existing unique constraint.",
                request
        );
    }

    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    public ProblemDetail handleOptimisticLock(ObjectOptimisticLockingFailureException ex, HttpServletRequest request) {
        return buildProblem(
                HttpStatus.CONFLICT,
                "urn:postyard:error:optimistic-lock-conflict",
                "Concurrent Modification Conflict",
                "The message was updated concurrently by another operation; please retry.",
                request
        );
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ProblemDetail handleResponseStatus(ResponseStatusException ex, HttpServletRequest request) {
        HttpStatus status = HttpStatus.resolve(ex.getStatusCode().value());
        HttpStatus resolved = status != null ? status : HttpStatus.INTERNAL_SERVER_ERROR;
        String detail = ex.getReason() != null ? ex.getReason() : resolved.getReasonPhrase();
        return buildProblem(resolved, "urn:postyard:error:http-" + resolved.value(), resolved.getReasonPhrase(), detail, request);
    }

    @ExceptionHandler(Exception.class)
    public ProblemDetail handleUnexpected(Exception ex, HttpServletRequest request) {
        log.error("Unhandled exception on {} {}: {}", request.getMethod(), request.getRequestURI(), ex.getMessage(), ex);
        return buildProblem(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "urn:postyard:error:internal-error",
                "Internal Server Error",
                "An unexpected error occurred while processing the request.",
                request
        );
    }

    private static ProblemDetail buildProblem(
            HttpStatus status,
            String typeUrn,
            String title,
            String detailMessage,
            HttpServletRequest request
    ) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detailMessage);
        problem.setType(URI.create(typeUrn));
        problem.setTitle(title);
        problem.setInstance(URI.create(request.getRequestURI()));
        problem.setProperty("correlationId", CorrelationIdFilter.resolve(request));
        problem.setProperty("timestamp", Instant.now().toString());
        return problem;
    }
}
