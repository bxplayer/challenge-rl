package com.challenge.payments.domain.model;

import java.time.Instant;

/**
 * Registro de una Idempotency-Key ya usada: qué pedido llegó (su huella) y qué transacción creó.
 */
public record IdempotencyRecord(String userId, String key, String requestHash, String transactionId,
                                Instant createdAt) {

    public IdempotencyRecord {
        Require.notBlank(userId, "user_id");
        Require.notBlank(key, "Idempotency-Key");
        Require.notBlank(requestHash, "request_hash");
        Require.notBlank(transactionId, "transaction_id");
        Require.notNull(createdAt, "created_at");
    }

    public boolean matches(String otherRequestHash) {
        return requestHash.equals(otherRequestHash);
    }
}
