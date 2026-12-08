package com.challenge.payments.application.usecase;

import com.challenge.payments.domain.model.PageRequest;
import com.challenge.payments.domain.model.PageResult;
import com.challenge.payments.domain.model.Transaction;
import com.challenge.payments.domain.model.TransactionSearchCriteria;
import com.challenge.payments.domain.port.TransactionRepository;
import org.springframework.stereotype.Service;

/** Historial de un usuario: sus transacciones y los P2P que recibió, filtrado, ordenado y paginado. */
@Service
public class SearchTransactionsUseCase {

    private final TransactionRepository transactions;

    public SearchTransactionsUseCase(TransactionRepository transactions) {
        this.transactions = transactions;
    }

    public PageResult<Transaction> execute(TransactionSearchCriteria criteria, PageRequest page) {
        return transactions.search(criteria, page);
    }
}
