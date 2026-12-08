package com.challenge.payments.api.controller;

import com.challenge.payments.api.dto.TransactionPageResponse;
import com.challenge.payments.api.dto.TransactionResponse;
import com.challenge.payments.api.mapper.TransactionApiMapper;
import com.challenge.payments.api.sse.SseEmitterRegistry;
import com.challenge.payments.application.usecase.SearchTransactionsUseCase;
import com.challenge.payments.domain.exception.DomainValidationException;
import com.challenge.payments.domain.model.PageRequest;
import com.challenge.payments.domain.model.PageResult;
import com.challenge.payments.domain.model.SortDirection;
import com.challenge.payments.domain.model.SortField;
import com.challenge.payments.domain.model.TransactionSearchCriteria;
import com.challenge.payments.domain.model.TransactionStatus;
import com.challenge.payments.domain.model.TransactionType;
import jakarta.servlet.http.HttpServletRequest;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Historial de transacciones de un usuario, con búsqueda, filtros, orden y paginación.
 */
@RestController
@RequestMapping("/api/v1/users/{user_id}/transactions")
class UserTransactionsController {

    private static final Set<String> ALLOWED_PARAMS = Set.of(
            "type", "status", "currency", "from", "to", "min_amount", "max_amount", "q", "sort", "page", "size");

    // Nombre en la API (snake_case) → campo de orden del dominio
    private static final Map<String, SortField> SORT_FIELDS = Map.of(
            "created_at", SortField.CREATED_AT,
            "amount", SortField.AMOUNT,
            "status", SortField.STATUS);

    private final SearchTransactionsUseCase searchTransactions;
    private final TransactionApiMapper mapper;
    private final SseEmitterRegistry sse;

    UserTransactionsController(SearchTransactionsUseCase searchTransactions, TransactionApiMapper mapper,
                               SseEmitterRegistry sse) {
        this.searchTransactions = searchTransactions;
        this.mapper = mapper;
        this.sse = sse;
    }

    /**
     * Cambios de estado de las transacciones del usuario en tiempo real (Server-Sent Events). Primero llega un
     * evento "connected"; después, un "status-changed" por cada cambio, como dueño o como receptor de un P2P.
     */
    @GetMapping(path = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    SseEmitter stream(@PathVariable("user_id") String userId) {
        return sse.subscribe(userId);
    }

    @GetMapping
    TransactionPageResponse list(
            @PathVariable("user_id") String userId,
            @RequestParam(name = "type", required = false) List<TransactionType> types,
            @RequestParam(name = "status", required = false) List<TransactionStatus> statuses,
            @RequestParam(name = "currency", required = false) List<String> currencies,
            @RequestParam(name = "from", required = false) Instant from,
            @RequestParam(name = "to", required = false) Instant to,
            @RequestParam(name = "min_amount", required = false) BigDecimal minAmount,
            @RequestParam(name = "max_amount", required = false) BigDecimal maxAmount,
            @RequestParam(name = "q", required = false) String text,
            @RequestParam(name = "sort", defaultValue = "created_at,desc") String sort,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "" + PageRequest.DEFAULT_SIZE) int size,
            HttpServletRequest request) {

        rejectUnknownParameters(request);

        TransactionSearchCriteria criteria = new TransactionSearchCriteria(userId, toSet(types), toSet(statuses),
                TransactionSearchCriteria.currencies(toSet(currencies)), from, to, minAmount, maxAmount, text);
        PageRequest pageRequest = parseSort(sort, page, size);

        PageResult<TransactionResponse> result = searchTransactions.execute(criteria, pageRequest)
                .map(mapper::toResponse);
        return new TransactionPageResponse(result.content(), result.page(), result.size(),
                result.totalElements(), result.totalPages());
    }

    /** Un filtro mal escrito ("staus") es un error: ignorarlo devolvería el historial sin filtrar. */
    private static void rejectUnknownParameters(HttpServletRequest request) {
        for (String name : Collections.list(request.getParameterNames())) {
            if (!ALLOWED_PARAMS.contains(name)) {
                throw new DomainValidationException("Unknown parameter '%s'; allowed: %s"
                        .formatted(name, String.join(", ", ALLOWED_PARAMS.stream().sorted().toList())));
            }
        }
    }

    /** "amount,asc" → AMOUNT ascendente. Sin dirección, ascendente. */
    private static PageRequest parseSort(String sort, int page, int size) {
        String[] parts = sort.split(",", -1);
        SortField field = SORT_FIELDS.get(parts[0].strip().toLowerCase(Locale.ROOT));
        if (field == null || parts.length > 2) {
            throw new DomainValidationException(
                    "Invalid sort '%s'; expected field[,asc|desc] with field one of created_at, amount, status"
                            .formatted(sort));
        }
        SortDirection direction = SortDirection.ASC;
        if (parts.length == 2) {
            String dir = parts[1].strip().toLowerCase(Locale.ROOT);
            if (!dir.equals("asc") && !dir.equals("desc")) {
                throw new DomainValidationException(
                        "Invalid sort direction '%s'; expected asc or desc".formatted(parts[1]));
            }
            direction = dir.equals("asc") ? SortDirection.ASC : SortDirection.DESC;
        }
        return new PageRequest(page, size, field, direction);
    }

    private static <T> Set<T> toSet(List<T> values) {
        return values == null ? Set.of() : new HashSet<>(values);
    }
}
