package com.challenge.payments.application.usecase;

import com.challenge.payments.domain.model.Transaction;

/**
 * @param replayed true si la Idempotency-Key ya existía y se devolvió la transacción original
 */
public record CreateTransactionResult(Transaction transaction, boolean replayed) {
}
