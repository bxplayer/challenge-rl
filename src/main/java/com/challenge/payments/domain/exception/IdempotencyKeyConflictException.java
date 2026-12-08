package com.challenge.payments.domain.exception;

/** La misma Idempotency-Key se reutilizó con un pedido distinto (otro monto, otro destino...). */
public class IdempotencyKeyConflictException extends DomainException {

    public IdempotencyKeyConflictException(String idempotencyKey) {
        super("Idempotency-Key '%s' was already used with a different request".formatted(idempotencyKey));
    }
}
