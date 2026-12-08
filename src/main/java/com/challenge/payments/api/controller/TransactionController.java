package com.challenge.payments.api.controller;

import com.challenge.payments.api.dto.CreateTransactionRequest;
import com.challenge.payments.api.dto.TransactionResponse;
import com.challenge.payments.api.mapper.TransactionApiMapper;
import com.challenge.payments.application.usecase.CreateTransactionResult;
import com.challenge.payments.application.usecase.CreateTransactionUseCase;
import com.challenge.payments.application.usecase.GetTransactionUseCase;
import com.challenge.payments.domain.exception.DomainValidationException;
import jakarta.validation.Valid;
import java.net.URI;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RestController
@RequestMapping("/api/v1/transactions")
class TransactionController {

    static final String IDEMPOTENCY_KEY = "Idempotency-Key";
    static final String IDEMPOTENT_REPLAYED = "Idempotent-Replayed";
    private static final int MAX_KEY_LENGTH = 255;

    private final CreateTransactionUseCase createTransaction;
    private final GetTransactionUseCase getTransaction;
    private final TransactionApiMapper mapper;

    TransactionController(CreateTransactionUseCase createTransaction, GetTransactionUseCase getTransaction,
                          TransactionApiMapper mapper) {
        this.createTransaction = createTransaction;
        this.getTransaction = getTransaction;
        this.mapper = mapper;
    }

    /**
     * Inicia un pago. Responde 202 Accepted: el pago quedó registrado en PENDING y se procesa después.
     * Un reintento con la misma Idempotency-Key devuelve la misma respuesta, con Idempotent-Replayed: true.
     */
    @PostMapping
    ResponseEntity<TransactionResponse> create(@RequestHeader(IDEMPOTENCY_KEY) String idempotencyKey,
                                               @Valid @RequestBody CreateTransactionRequest request) {
        if (idempotencyKey.isBlank() || idempotencyKey.length() > MAX_KEY_LENGTH) {
            throw new DomainValidationException(
                    "%s must have between 1 and %d characters".formatted(IDEMPOTENCY_KEY, MAX_KEY_LENGTH));
        }

        CreateTransactionResult result = createTransaction.execute(mapper.toCommand(request), idempotencyKey);

        URI location = ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/api/v1/transactions/{id}")
                .buildAndExpand(result.transaction().id())
                .toUri();
        ResponseEntity.BodyBuilder response = ResponseEntity.accepted().location(location);
        if (result.replayed()) {
            response.header(IDEMPOTENT_REPLAYED, "true");
        }
        return response.body(mapper.toResponse(result.transaction()));
    }

    /** Consulta una transacción y su estado actual. */
    @GetMapping("/{id}")
    TransactionResponse get(@PathVariable String id) {
        return mapper.toResponse(getTransaction.execute(id));
    }
}
