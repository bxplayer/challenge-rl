package com.challenge.payments.domain.port;

/**
 * Otro pedido guardó la misma Idempotency-Key antes (dos requests simultáneos).
 * No es un error del cliente: el caso de uso la atrapa y devuelve la transacción ganadora.
 */
public class DuplicateIdempotencyKeyException extends RuntimeException {

    public DuplicateIdempotencyKeyException(String userId, String key, Throwable cause) {
        super("Idempotency-Key '%s' already exists for user %s".formatted(key, userId), cause);
    }
}
