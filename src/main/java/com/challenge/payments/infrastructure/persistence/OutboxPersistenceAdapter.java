package com.challenge.payments.infrastructure.persistence;

import com.challenge.payments.domain.event.DomainEvent;
import com.challenge.payments.domain.event.TransactionCreated;
import com.challenge.payments.domain.event.TransactionStatusChanged;
import com.challenge.payments.domain.model.FxQuote;
import com.challenge.payments.domain.port.OutboxRepository;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

/**
 * Adaptador de {@link OutboxRepository}: guarda el evento como JSON en la tabla outbox.
 * El formato del payload es el contrato con quienes consuman el evento desde Kafka.
 */
@Repository
class OutboxPersistenceAdapter implements OutboxRepository {

    private final EntityManager entityManager;
    private final JsonMapper json = JsonMapper.builder().build();

    OutboxPersistenceAdapter(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    public void append(DomainEvent event) {
        entityManager.persist(new OutboxEventEntity(event.eventId(), event.aggregateId(), event.eventType(),
                json.writeValueAsString(payload(event)), event.occurredAt()));
    }

    private static Object payload(DomainEvent event) {
        if (event instanceof TransactionCreated created) {
            return new TransactionCreatedPayload(created.eventId(), created.eventType(), created.transactionId(),
                    created.type().name(), created.userId(), created.amount().amount(),
                    created.amount().currency().getCurrencyCode(), created.fx().map(FxPayload::of).orElse(null),
                    created.occurredAt());
        }
        if (event instanceof TransactionStatusChanged changed) {
            return new TransactionStatusChangedPayload(changed.eventId(), changed.eventType(),
                    changed.transactionId(), changed.type().name(), changed.userId(), changed.counterpartyId(),
                    changed.previousStatus().name(), changed.newStatus().name(), changed.occurredAt());
        }
        throw new IllegalStateException("Unknown event type: " + event.getClass());
    }

    record TransactionStatusChangedPayload(@JsonProperty("event_id") UUID eventId,
                                           @JsonProperty("event_type") String eventType,
                                           @JsonProperty("transaction_id") String transactionId,
                                           @JsonProperty("type") String type,
                                           @JsonProperty("user_id") String userId,
                                           @JsonProperty("counterparty_id") String counterpartyId,
                                           @JsonProperty("previous_status") String previousStatus,
                                           @JsonProperty("status") String status,
                                           @JsonProperty("occurred_at") Instant occurredAt) {
    }

    record TransactionCreatedPayload(@JsonProperty("event_id") UUID eventId,
                                     @JsonProperty("event_type") String eventType,
                                     @JsonProperty("transaction_id") String transactionId,
                                     @JsonProperty("type") String type,
                                     @JsonProperty("user_id") String userId,
                                     @JsonProperty("amount") BigDecimal amount,
                                     @JsonProperty("currency") String currency,
                                     @JsonInclude(JsonInclude.Include.NON_NULL) @JsonProperty("fx") FxPayload fx,
                                     @JsonProperty("occurred_at") Instant occurredAt) {
    }

    record FxPayload(@JsonProperty("charged_amount") BigDecimal chargedAmount,
                     @JsonProperty("charged_currency") String chargedCurrency,
                     @JsonProperty("rate") BigDecimal rate,
                     @JsonProperty("rate_published_at") Instant ratePublishedAt) {

        static FxPayload of(FxQuote fx) {
            return new FxPayload(fx.charged().amount(), fx.charged().currency().getCurrencyCode(), fx.rate(),
                    fx.ratePublishedAt());
        }
    }
}
