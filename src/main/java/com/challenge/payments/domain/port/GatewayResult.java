package com.challenge.payments.domain.port;

/**
 * Respuesta de un sistema externo (red de tarjetas, red bancaria, ledger) a una operación.
 * Un error temporal (timeout, red caída) no es un resultado: es {@link GatewayUnavailableException} y se reintenta.
 */
public sealed interface GatewayResult {

    /** La operación se hizo. reference identifica la operación en el sistema externo (para capturarla o anularla). */
    record Approved(String reference) implements GatewayResult {
        public Approved {
            if (reference == null || reference.isBlank()) {
                throw new IllegalArgumentException("reference is required");
            }
        }
    }

    /** El sistema externo rechazó la operación (fondos insuficientes, tarjeta inválida...). Reintentar no sirve. */
    record Declined(String reason) implements GatewayResult {
        public Declined {
            if (reason == null || reason.isBlank()) {
                throw new IllegalArgumentException("reason is required");
            }
        }
    }

    default boolean isApproved() {
        return this instanceof Approved;
    }
}
