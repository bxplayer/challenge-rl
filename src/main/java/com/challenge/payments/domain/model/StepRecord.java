package com.challenge.payments.domain.model;

import java.time.Instant;
import java.util.Optional;

/**
 * Lo que quedó anotado de un paso de la saga: si el sistema externo lo aprobó (con su referencia) o lo rechazó
 * (con el motivo). Es el "cuaderno" que permite retomar una saga interrumpida sin repetir pasos.
 *
 * @param externalReference id que devolvió el sistema externo; solo si se aprobó
 * @param detail            motivo del rechazo; solo si se rechazó
 */
public record StepRecord(String transactionId, String step, boolean approved, String externalReference,
                         String detail, Instant recordedAt) {

    public StepRecord {
        Require.notBlank(transactionId, "transaction_id");
        Require.notBlank(step, "step");
        Require.notNull(recordedAt, "recorded_at");
        if (approved) {
            Require.notBlank(externalReference, "external_reference");
        } else {
            Require.notBlank(detail, "detail");
        }
    }

    public static StepRecord approved(String transactionId, String step, String externalReference, Instant at) {
        return new StepRecord(transactionId, step, true, externalReference, null, at);
    }

    public static StepRecord declined(String transactionId, String step, String reason, Instant at) {
        return new StepRecord(transactionId, step, false, null, reason, at);
    }

    public Optional<String> reference() {
        return Optional.ofNullable(externalReference);
    }
}
