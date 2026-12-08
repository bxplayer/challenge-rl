package com.challenge.payments.infrastructure.messaging;

import com.challenge.payments.application.notification.StatusChangedHandler;
import com.challenge.payments.domain.event.TransactionStatusChanged;
import com.challenge.payments.domain.model.TransactionStatus;
import com.challenge.payments.domain.model.TransactionType;
import java.time.Instant;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Adaptador de entrada de las notificaciones: recibe de Kafka cada cambio de estado y lo pasa al caso de uso.
 * <ul>
 *   <li><b>Un grupo por instancia</b> (nombre con un UUID aleatorio): cada instancia recibe todos los cambios
 *       (broadcast) y avisa solo a los usuarios que tiene conectados. Con un grupo compartido, Kafka repartiría los
 *       mensajes y el aviso podría caer en una instancia que no tiene al usuario.</li>
 *   <li><b>{@code auto.offset.reset=latest}</b>: un grupo nuevo empieza desde ahora. Con earliest, cada arranque
 *       releería todo el historial del topic y mandaría avisos viejos.</li>
 *   <li><b>Sin reintentos ni DLT</b>: la notificación es mejor esfuerzo. Un error se registra y se sigue: un mensaje
 *       raro no puede frenar los avisos ni terminar en la DLT del procesador.</li>
 * </ul>
 */
@Component
class TransactionStatusChangedListener {

    static final String LISTENER_ID = "payments-notifier";

    private static final Logger log = LoggerFactory.getLogger(TransactionStatusChangedListener.class);

    // Mapper propio: el formato es el contrato del outbox, independiente de la configuración de la API
    private final JsonMapper json = JsonMapper.builder().build();
    private final StatusChangedHandler handler;

    TransactionStatusChangedListener(StatusChangedHandler handler) {
        this.handler = handler;
    }

    @KafkaListener(
            id = LISTENER_ID,
            idIsGroup = false,
            groupId = "payments-notifier-#{T(java.util.UUID).randomUUID()}",
            topics = "${payments.kafka.topics.status-changed}",
            concurrency = "1",
            autoStartup = "${payments.notifier.enabled:true}",
            properties = "auto.offset.reset=latest")
    void onStatusChanged(ConsumerRecord<String, String> record) {
        try {
            handler.handle(parse(record.value()));
        } catch (RuntimeException e) {
            log.warn("Skipping status notification at {}-{}@{}: {}", record.topic(), record.partition(),
                    record.offset(), e.getMessage());
        }
    }

    /** El payload que escribió el outbox (OutboxPersistenceAdapter.TransactionStatusChangedPayload). */
    private TransactionStatusChanged parse(String value) {
        JsonNode node = json.readTree(value);
        JsonNode counterparty = node.get("counterparty_id");
        return new TransactionStatusChanged(
                UUID.fromString(node.required("event_id").asString()),
                node.required("transaction_id").asString(),
                TransactionType.valueOf(node.required("type").asString()),
                node.required("user_id").asString(),
                counterparty == null || counterparty.isNull() ? null : counterparty.asString(),
                TransactionStatus.valueOf(node.required("previous_status").asString()),
                TransactionStatus.valueOf(node.required("status").asString()),
                Instant.parse(node.required("occurred_at").asString()));
    }
}
