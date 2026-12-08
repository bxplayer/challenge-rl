package com.challenge.payments.domain.model;

/**
 * Referencia única de una operación contra un sistema externo: id de la transacción + nombre del paso
 * (por ejemplo "abc123:capture"). Si un reintento repite la llamada, el sistema externo la reconoce y no la duplica.
 */
public record OperationReference(String value) {

    public OperationReference {
        Require.notBlank(value, "operation reference");
    }

    public static OperationReference of(String transactionId, String step) {
        Require.notBlank(transactionId, "transaction id");
        Require.notBlank(step, "step");
        return new OperationReference(transactionId + ":" + step);
    }

    @Override
    public String toString() {
        return value;
    }
}
