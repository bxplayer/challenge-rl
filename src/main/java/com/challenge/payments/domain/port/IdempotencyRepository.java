package com.challenge.payments.domain.port;

import com.challenge.payments.domain.model.IdempotencyRecord;
import java.util.Optional;

/**
 * Puerto de salida: registro de las Idempotency-Key ya usadas.
 */
public interface IdempotencyRepository {

    Optional<IdempotencyRecord> find(String userId, String key);

    /**
     * Guarda el registro. Si otro pedido ya guardó la misma key para el mismo usuario,
     * lanza {@link DuplicateIdempotencyKeyException}.
     */
    void save(IdempotencyRecord record);
}
