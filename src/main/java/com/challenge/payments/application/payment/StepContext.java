package com.challenge.payments.application.payment;

import com.challenge.payments.domain.model.OperationReference;
import com.challenge.payments.domain.model.Transaction;
import java.util.Map;

/**
 * Lo que un paso necesita saber: la transacción y las referencias que devolvieron los pasos anteriores
 * (la captura usa la autorización; la devolución usa el débito).
 */
public final class StepContext {

    private final Transaction transaction;
    private final Map<String, String> approvedReferences;

    private StepContext(Transaction transaction, Map<String, String> approvedReferences) {
        this.transaction = transaction;
        this.approvedReferences = Map.copyOf(approvedReferences);
    }

    /** @param approvedReferences nombre del paso aprobado → referencia que devolvió el sistema externo */
    public static StepContext of(Transaction transaction, Map<String, String> approvedReferences) {
        return new StepContext(transaction, approvedReferences);
    }

    public Transaction transaction() {
        return transaction;
    }

    /** Referencia externa de un paso anterior ya aprobado. */
    public String referenceOf(String step) {
        String reference = approvedReferences.get(step);
        if (reference == null) {
            throw new IllegalStateException("Step '%s' of transaction %s has no approved reference"
                    .formatted(step, transaction.id()));
        }
        return reference;
    }

    /** Referencia única de la operación de este paso hacia el sistema externo: "transacción:paso". */
    public OperationReference operation(String step) {
        return OperationReference.of(transaction.id(), step);
    }
}
