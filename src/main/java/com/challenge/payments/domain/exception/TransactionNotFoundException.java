package com.challenge.payments.domain.exception;

public class TransactionNotFoundException extends DomainException {

    public TransactionNotFoundException(String transactionId) {
        super("Transaction %s not found".formatted(transactionId));
    }
}
