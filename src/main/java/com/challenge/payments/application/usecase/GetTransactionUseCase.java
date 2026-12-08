package com.challenge.payments.application.usecase;

import com.challenge.payments.domain.exception.TransactionNotFoundException;
import com.challenge.payments.domain.model.Transaction;
import com.challenge.payments.domain.port.TransactionRepository;
import org.springframework.stereotype.Service;

/** Consulta una transacción y su estado. */
@Service
public class GetTransactionUseCase {

    private final TransactionRepository transactions;

    public GetTransactionUseCase(TransactionRepository transactions) {
        this.transactions = transactions;
    }

    public Transaction execute(String transactionId) {
        return transactions.findById(transactionId)
                .orElseThrow(() -> new TransactionNotFoundException(transactionId));
    }
}
