package com.challenge.payments.domain.event;

import java.time.Instant;
import java.util.UUID;

/**
 * Algo que pasó en el dominio y que otros componentes necesitan saber. Se guarda en el outbox
 * y el relay lo publica en Kafka.
 */
public sealed interface DomainEvent permits TransactionCreated, TransactionStatusChanged {

    /** Id único del evento: el consumer lo usa para descartar duplicados. */
    UUID eventId();

    /** Id de la transacción: es la key del mensaje en Kafka, así sus eventos quedan en orden. */
    String aggregateId();

    String eventType();

    Instant occurredAt();
}
