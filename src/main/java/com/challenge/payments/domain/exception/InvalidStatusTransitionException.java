package com.challenge.payments.domain.exception;

import com.challenge.payments.domain.model.TransactionStatus;

/** Cambio de estado que la máquina de estados no permite (por ejemplo, reprocesar una transacción terminada). */
public class InvalidStatusTransitionException extends DomainException {

    public InvalidStatusTransitionException(String transactionId, TransactionStatus from, TransactionStatus to) {
        super("Transaction %s cannot transition from %s to %s".formatted(transactionId, from, to));
    }
}
