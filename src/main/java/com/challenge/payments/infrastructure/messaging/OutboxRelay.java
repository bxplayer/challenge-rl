package com.challenge.payments.infrastructure.messaging;

import com.challenge.payments.infrastructure.persistence.OutboxEventEntity;
import com.challenge.payments.infrastructure.persistence.OutboxEventJpaRepository;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.springframework.data.domain.Limit;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Publica en Kafka los eventos pendientes del outbox.
 * <p>
 * En una sola transacción: toma un lote con {@code FOR UPDATE SKIP LOCKED} (otras instancias saltan esas filas en
 * lugar de esperarlas; ver {@link OutboxEventJpaRepository#lockPending}), lo publica, espera la confirmación de Kafka y recién ahí marca {@code sent_at}. Si Kafka
 * falla, el rollback deja los eventos pendientes para la próxima pasada.
 * <p>
 * La entrega es "al menos una vez": si la app se cae entre la confirmación de Kafka y el commit, el lote se vuelve a
 * publicar. El procesador lo absorbe porque la saga es idempotente; event_id viaja en un header para trazabilidad.
 */
public class OutboxRelay {

    static final String EVENT_ID_HEADER = "event_id";
    static final String EVENT_TYPE_HEADER = "event_type";

    private final OutboxEventJpaRepository outbox;
    private final TransactionTemplate dbTransaction;
    private final KafkaTemplate<String, String> kafka;
    private final KafkaTopics topics;
    private final Clock clock;
    private final int batchSize;
    private final long sendTimeoutMillis;

    public OutboxRelay(OutboxEventJpaRepository outbox, TransactionTemplate dbTransaction, KafkaTemplate<String, String> kafka,
                       KafkaTopics topics, Clock clock, int batchSize, long sendTimeoutMillis) {
        this.outbox = outbox;
        this.dbTransaction = dbTransaction;
        this.kafka = kafka;
        this.topics = topics;
        this.clock = clock;
        this.batchSize = batchSize;
        this.sendTimeoutMillis = sendTimeoutMillis;
    }

    public int batchSize() {
        return batchSize;
    }

    /** Publica un lote y devuelve cuántos eventos quedaron enviados. Si Kafka falla, lanza y no marca ninguno. */
    public int relayBatch() {
        Integer sent = dbTransaction.execute(status -> {
            List<OutboxEventEntity> batch = outbox.lockPending(Limit.of(batchSize));
            if (batch.isEmpty()) {
                return 0;
            }

            // Se envía todo el lote y después se espera: el productor idempotente conserva el orden por partición
            List<CompletableFuture<SendResult<String, String>>> sends = new ArrayList<>(batch.size());
            for (OutboxEventEntity event : batch) {
                sends.add(kafka.send(toRecord(event)));
            }
            awaitAll(sends);

            // Las entidades están bloqueadas y administradas por JPA: el UPDATE de sent_at sale al confirmar
            Instant now = clock.instant();
            batch.forEach(event -> event.markSent(now));
            return batch.size();
        });
        return sent == null ? 0 : sent;
    }

    private ProducerRecord<String, String> toRecord(OutboxEventEntity event) {
        ProducerRecord<String, String> record = new ProducerRecord<>(topicFor(event.getEventType()),
                event.getAggregateId(), event.getPayload());
        record.headers().add(EVENT_ID_HEADER, event.getId().toString().getBytes(StandardCharsets.UTF_8));
        record.headers().add(EVENT_TYPE_HEADER, event.getEventType().getBytes(StandardCharsets.UTF_8));
        return record;
    }

    private String topicFor(String eventType) {
        return switch (eventType) {
            case "TransactionCreated" -> topics.transactionCreated();
            case "TransactionStatusChanged" -> topics.statusChanged();
            // Un tipo sin topic es un bug: mejor frenar y que se vea que perder el evento en silencio
            default -> throw new IllegalStateException("No topic for event type " + eventType);
        };
    }

    private void awaitAll(List<CompletableFuture<SendResult<String, String>>> sends) {
        try {
            CompletableFuture.allOf(sends.toArray(CompletableFuture[]::new))
                    .get(sendTimeoutMillis, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new KafkaPublishException("Interrupted while publishing the outbox", e);
        } catch (ExecutionException | TimeoutException e) {
            throw new KafkaPublishException("Kafka did not confirm the outbox batch", e);
        }
    }

    /** Kafka no confirmó el lote: los eventos siguen pendientes y se reintentan en la próxima pasada. */
    public static class KafkaPublishException extends RuntimeException {
        KafkaPublishException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
