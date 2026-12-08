package com.challenge.payments.application.payment;

import com.challenge.payments.domain.model.Transaction;
import com.challenge.payments.domain.model.TransactionType;
import java.util.List;

/**
 * Estrategia de un medio de pago: declara su receta (los pasos en orden y la compensación de cada uno).
 * La saga ejecuta cualquier receta igual; agregar un medio de pago es agregar una estrategia.
 */
public interface PaymentProcessor {

    TransactionType type();

    List<SagaStep> steps(Transaction transaction);

    /** Los detalles de la transacción con su tipo concreto; si no coincide, es un bug (la estrategia equivocada). */
    static <T> T detailsOf(Transaction transaction, Class<T> type) {
        if (!type.isInstance(transaction.details())) {
            throw new IllegalStateException("Transaction %s has %s, expected %s"
                    .formatted(transaction.id(), transaction.details().getClass().getSimpleName(), type.getSimpleName()));
        }
        return type.cast(transaction.details());
    }
}
