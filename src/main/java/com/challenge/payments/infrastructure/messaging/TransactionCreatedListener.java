package com.challenge.payments.infrastructure.messaging;

import com.challenge.payments.application.payment.PaymentSaga;
import com.challenge.payments.domain.model.TransactionStatus;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Adaptador de entrada: recibe de Kafka los eventos de transacciones creadas y corre la saga de cada una.
 * <ul>
 *   <li>Todas las instancias usan el mismo grupo: Kafka entrega cada evento a una sola y reparte las particiones
 *       entre ellas. La key es el id de la transacción, así que sus eventos se procesan de a uno y en orden.</li>
 *   <li>El offset se confirma después de procesar (ack-mode record): si la app se cae antes, el evento se vuelve a
 *       entregar y la saga retoma desde los pasos que ya anotó.</li>
 *   <li>Un evento repetido no necesita inbox: si la transacción ya terminó, la saga no hace nada, y un paso ya
 *       anotado no se repite.</li>
 * </ul>
 */
@Component
class TransactionCreatedListener {

    static final String GROUP = "payments-processor";

    private static final Logger log = LoggerFactory.getLogger(TransactionCreatedListener.class);

    private final PaymentSaga saga;

    TransactionCreatedListener(PaymentSaga saga) {
        this.saga = saga;
    }

    @KafkaListener(
            id = GROUP,
            groupId = GROUP,
            topics = "${payments.kafka.topics.transaction-created}",
            concurrency = "${payments.processor.concurrency:3}",
            autoStartup = "${payments.processor.enabled:true}")
    void onTransactionCreated(ConsumerRecord<String, String> record) {
        String transactionId = transactionId(record);
        TransactionStatus status = saga.process(transactionId);
        log.info("Transaction {} processed: {}", transactionId, status);
    }

    /** La key del mensaje es el id de la transacción (la pone el relay del outbox). */
    static String transactionId(ConsumerRecord<?, ?> record) {
        if (!(record.key() instanceof String key) || key.isBlank()) {
            throw new IllegalArgumentException("Message without transaction id key at %s-%d@%d"
                    .formatted(record.topic(), record.partition(), record.offset()));
        }
        return key;
    }
}
