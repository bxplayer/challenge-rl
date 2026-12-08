package com.challenge.payments.api.error;

import com.challenge.payments.domain.exception.DomainException;
import com.challenge.payments.domain.exception.DomainValidationException;
import com.challenge.payments.domain.exception.ExchangeRateNotAvailableException;
import com.challenge.payments.domain.exception.IdempotencyKeyConflictException;
import com.challenge.payments.domain.exception.InvalidStatusTransitionException;
import com.challenge.payments.domain.exception.TransactionNotFoundException;
import java.net.URI;
import java.time.Instant;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.TypeMismatchException;
import org.springframework.core.ResolvableType;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import tools.jackson.databind.exc.InvalidTypeIdException;
import tools.jackson.databind.exc.MismatchedInputException;
import tools.jackson.databind.exc.UnrecognizedPropertyException;

/**
 * Traduce excepciones a respuestas RFC 7807 (application/problem+json).
 * <ul>
 *   <li>{@link DomainException}: el request no cumple una regla → 4xx con el mensaje del dominio.</li>
 *   <li>Cualquier otra excepción: error nuestro → 500 con un mensaje genérico (el detalle va solo al log).</li>
 * </ul>
 * Los errores propios de Spring MVC (header faltante, 405, 415...) los resuelve la clase base.
 */
@RestControllerAdvice
class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);
    private static final String TYPE_BASE = "https://api.payments.example/errors/";

    record FieldError(String field, String message) {
    }

    // ---------- Validación del body (Bean Validation) ----------

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex,
                                                                  HttpHeaders headers, HttpStatusCode status,
                                                                  WebRequest request) {
        List<FieldError> errors = ex.getBindingResult().getFieldErrors().stream()
                .map(e -> new FieldError(toSnakeCase(e.getField()), e.getDefaultMessage()))
                .sorted(Comparator.comparing(FieldError::field))
                .toList();
        ProblemDetail problem = problem(HttpStatus.BAD_REQUEST, "validation", "Invalid request",
                errors.size() == 1 ? "1 field is invalid" : errors.size() + " fields are invalid");
        problem.setProperty("errors", errors);
        return ResponseEntity.badRequest().body(problem);
    }

    // ---------- JSON ilegible: mal formado, type desconocido, campo desconocido ----------

    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(HttpMessageNotReadableException ex,
                                                                  HttpHeaders headers, HttpStatusCode status,
                                                                  WebRequest request) {
        String detail;
        Throwable cause = ex.getMostSpecificCause();
        if (cause instanceof InvalidTypeIdException) {
            detail = "Field 'type' is missing or invalid; expected one of CARD, BANK_TRANSFER, P2P";
        } else if (cause instanceof UnrecognizedPropertyException unknown) {
            detail = "Unknown field '%s'".formatted(unknown.getPropertyName());
        } else if (cause instanceof MismatchedInputException mismatch && !mismatch.getPath().isEmpty()) {
            detail = "Invalid value for field '%s'".formatted(mismatch.getPathReference());
        } else {
            detail = "Malformed JSON body";
        }
        return ResponseEntity.badRequest().body(problem(HttpStatus.BAD_REQUEST, "malformed-request",
                "Malformed request", detail));
    }

    // ---------- Parámetro con un valor del tipo incorrecto: page=abc, type=CRYPTO, from=ayer ----------

    @Override
    protected ResponseEntity<Object> handleTypeMismatch(TypeMismatchException ex, HttpHeaders headers,
                                                        HttpStatusCode status, WebRequest request) {
        String name = ex instanceof MethodArgumentTypeMismatchException mismatch ? mismatch.getName()
                : String.valueOf(ex.getPropertyName());
        // Un parámetro repetido (type=A&type=B) puede llegar como arreglo
        String value = ex.getValue() instanceof Object[] values
                ? Arrays.stream(values).map(String::valueOf).collect(Collectors.joining(","))
                : String.valueOf(ex.getValue());
        String detail = "Invalid value '%s' for parameter '%s'".formatted(value, name);

        Class<?> expected = ex instanceof MethodArgumentTypeMismatchException mismatch
                ? ResolvableType.forMethodParameter(mismatch.getParameter()).resolveGeneric(0)
                : null;
        if (expected == null && ex.getRequiredType() != null) {
            expected = ex.getRequiredType();
        }
        if (expected != null && expected.isEnum()) {
            detail += "; expected one of " + Arrays.stream(expected.getEnumConstants())
                    .map(Object::toString).collect(Collectors.joining(", "));
        } else if (expected == Instant.class) {
            detail += "; expected an ISO-8601 instant like 2024-10-14T00:00:00Z";
        }
        return ResponseEntity.badRequest().body(problem(HttpStatus.BAD_REQUEST, "invalid-parameter",
                "Invalid parameter", detail));
    }

    // ---------- Errores de dominio ----------

    @ExceptionHandler(DomainValidationException.class)
    ResponseEntity<ProblemDetail> validation(DomainValidationException ex) {
        return respond(HttpStatus.BAD_REQUEST, "validation", "Invalid request", ex);
    }

    @ExceptionHandler(TransactionNotFoundException.class)
    ResponseEntity<ProblemDetail> notFound(TransactionNotFoundException ex) {
        return respond(HttpStatus.NOT_FOUND, "not-found", "Transaction not found", ex);
    }

    @ExceptionHandler(InvalidStatusTransitionException.class)
    ResponseEntity<ProblemDetail> invalidTransition(InvalidStatusTransitionException ex) {
        return respond(HttpStatus.CONFLICT, "invalid-status-transition", "Invalid status transition", ex);
    }

    @ExceptionHandler(IdempotencyKeyConflictException.class)
    ResponseEntity<ProblemDetail> keyReused(IdempotencyKeyConflictException ex) {
        return respond(HttpStatus.UNPROCESSABLE_CONTENT, "idempotency-key-reused", "Idempotency-Key reused", ex);
    }

    @ExceptionHandler(ExchangeRateNotAvailableException.class)
    ResponseEntity<ProblemDetail> rateNotAvailable(ExchangeRateNotAvailableException ex) {
        return respond(HttpStatus.UNPROCESSABLE_CONTENT, "exchange-rate-not-available", "Exchange rate not available",
                ex);
    }

    /** Red de seguridad para una DomainException nueva sin handler propio. */
    @ExceptionHandler(DomainException.class)
    ResponseEntity<ProblemDetail> otherDomainError(DomainException ex) {
        return respond(HttpStatus.BAD_REQUEST, "domain-error", "Request rejected", ex);
    }

    // ---------- Todo lo demás es un error nuestro ----------

    @ExceptionHandler(Exception.class)
    ResponseEntity<ProblemDetail> unexpected(Exception ex) {
        log.error("Unexpected error", ex);
        return ResponseEntity.internalServerError().body(problem(HttpStatus.INTERNAL_SERVER_ERROR,
                "internal-error", "Internal error", "An unexpected error occurred"));
    }

    private static ResponseEntity<ProblemDetail> respond(HttpStatus status, String type, String title,
                                                         DomainException ex) {
        return ResponseEntity.status(status).body(problem(status, type, title, ex.getMessage()));
    }

    private static ProblemDetail problem(HttpStatus status, String type, String title, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setType(URI.create(TYPE_BASE + type));
        problem.setTitle(title);
        return problem;
    }

    /** merchant.merchantId → merchant.merchant_id, para hablar en los términos del JSON. */
    static String toSnakeCase(String field) {
        return field.replaceAll("([a-z0-9])([A-Z])", "$1_$2").toLowerCase();
    }
}
