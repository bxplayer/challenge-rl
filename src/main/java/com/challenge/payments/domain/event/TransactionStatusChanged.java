package com.challenge.payments.domain.event;

import com.challenge.payments.domain.model.Transaction;
import com.challenge.payments.domain.model.TransactionStatus;
import com.challenge.payments.domain.model.TransactionType;
import java.time.Instant;
import java.util.UUID;

/**
 * Una transacción cambió de estado. Lleva al dueño y a la contraparte para que las notificaciones en tiempo real
 * sepan a quién avisar (en un P2P, a los dos).
 *
 * @param counterpartyId receptor de un P2P; null en los demás tipos
 */
public record TransactionStatusChanged(UUID eventId, String transactionId, TransactionType type, String userId,
                                       String counterpartyId, TransactionStatus previousStatus,
                                       TransactionStatus newStatus, Instant occurredAt) implements DomainEvent {

    /** Arma el evento con el estado actual de la transacción, que acaba de pasar desde previousStatus. */
    public static TransactionStatusChanged of(Transaction tx, TransactionStatus previousStatus) {
        return new TransactionStatusChanged(UUID.randomUUID(), tx.id(), tx.type(), tx.userId(),
                tx.counterpartyId().orElse(null), previousStatus, tx.status(), tx.updatedAt());
    }

    @Override
    public String aggregateId() {
        return transactionId;
    }

    @Override
    public String eventType() {
        return "TransactionStatusChanged";
    }
}
