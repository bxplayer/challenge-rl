package com.challenge.payments.domain.event;

import com.challenge.payments.domain.model.FxQuote;
import com.challenge.payments.domain.model.Money;
import com.challenge.payments.domain.model.Transaction;
import com.challenge.payments.domain.model.TransactionType;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** Se creó una transacción y quedó en PENDING, lista para procesar. Lleva la cotización si se convierte. */
public record TransactionCreated(UUID eventId, String transactionId, TransactionType type, String userId,
                                 Money amount, Optional<FxQuote> fx, Instant occurredAt) implements DomainEvent {

    public static TransactionCreated of(Transaction tx) {
        return new TransactionCreated(UUID.randomUUID(), tx.id(), tx.type(), tx.userId(), tx.amount(), tx.fx(),
                tx.createdAt());
    }

    @Override
    public String aggregateId() {
        return transactionId;
    }

    @Override
    public String eventType() {
        return "TransactionCreated";
    }
}
