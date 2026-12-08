package com.challenge.payments.domain.port;

import java.util.Optional;

/**
 * Puerto de salida: atajo rápido de idempotencia. Recuerda las keys ya completadas para responder un reintento sin
 * abrir una transacción de base. No es la fuente de verdad (lo es {@link IdempotencyRepository}): si el caché no
 * responde, {@link #lookup} devuelve vacío y el flujo sigue contra la base.
 */
public interface IdempotencyCache {

    /** Resultado de una key ya completada; vacío si no se conoce o si el caché no responde. */
    Optional<Completed> lookup(String userId, String key);

    /** Recuerda que la key se completó: los reintentos se responden sin abrir una transacción. */
    void complete(String userId, String key, String requestHash, String transactionId);

    record Completed(String requestHash, String transactionId) {
    }
}
