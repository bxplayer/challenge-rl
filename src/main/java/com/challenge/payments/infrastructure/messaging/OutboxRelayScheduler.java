package com.challenge.payments.infrastructure.messaging;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Corre el relay cada poco tiempo. Si el lote vino lleno, sigue enseguida con el próximo; si vino vacío o Kafka
 * falló, espera al próximo turno. Se puede apagar con payments.outbox.relay.enabled=false (lo usan algunos tests).
 */
@Component
@ConditionalOnBooleanProperty(name = "payments.outbox.relay.enabled", matchIfMissing = true)
class OutboxRelayScheduler {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelayScheduler.class);

    private final OutboxRelay relay;

    OutboxRelayScheduler(OutboxRelay relay) {
        this.relay = relay;
    }

    @Scheduled(fixedDelayString = "${payments.outbox.relay.interval:500ms}")
    void run() {
        try {
            int sent;
            do {
                sent = relay.relayBatch();
                if (sent > 0) {
                    log.debug("Outbox relay published {} events", sent);
                }
            } while (sent == relay.batchSize());
        } catch (RuntimeException e) {
            // Kafka caído o lento: los eventos siguen en el outbox y se reintentan en el próximo turno
            log.warn("Outbox relay could not publish, will retry: {}", e.getMessage());
        }
    }
}
