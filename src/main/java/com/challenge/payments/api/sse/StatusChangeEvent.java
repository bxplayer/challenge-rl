package com.challenge.payments.api.sse;

import com.challenge.payments.domain.event.TransactionStatusChanged;
import com.challenge.payments.domain.model.TransactionStatus;
import com.challenge.payments.domain.model.TransactionType;
import java.time.Instant;
import java.util.UUID;

/** El JSON de un evento SSE "status-changed" (sale en snake_case, como el resto de la API). */
public record StatusChangeEvent(UUID eventId, String transactionId, TransactionType type, String userId,
                                String counterpartyId, TransactionStatus previousStatus, TransactionStatus status,
                                Instant occurredAt) {

    static StatusChangeEvent of(TransactionStatusChanged change) {
        return new StatusChangeEvent(change.eventId(), change.transactionId(), change.type(), change.userId(),
                change.counterpartyId(), change.previousStatus(), change.newStatus(), change.occurredAt());
    }
}
