package com.challenge.payments.infrastructure.messaging;

import com.challenge.payments.application.payment.PaymentSaga;
import com.challenge.payments.domain.exception.TransactionNotFoundException;
import com.challenge.payments.domain.port.GatewayUnavailableException;
import java.time.Duration;
import org.apache.kafka.common.TopicPartition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.ConsumerRecordRecoverer;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.ExponentialBackOff;

/**
 * Qué pasa cuando procesar un mensaje falla.
 * <ul>
 *   <li>Error temporal (un sistema no responde, la base parpadea): se reintenta el mismo mensaje con espera
 *       creciente (payments.processor.retry).</li>
 *   <li>Error que reintentar no arregla (mensaje mal formado, transacción inexistente): sin reintentos.</li>
 *   <li>Cuando no queda nada por intentar, el mensaje va a la DLT con la causa en sus headers, y si el problema era
 *       un sistema externo, la saga se da por vencida y deshace lo hecho. Ningún pago queda colgado.</li>
 * </ul>
 * Spring Boot le pone este manejador al listener por ser el único CommonErrorHandler.
 */
@Configuration(proxyBeanMethods = false)
class ProcessorErrorHandling {

    private static final Logger log = LoggerFactory.getLogger(ProcessorErrorHandling.class);

    @Bean
    CommonErrorHandler processorErrorHandler(KafkaTemplate<String, String> kafka, KafkaTopics topics,
                                             PaymentSaga saga,
                                             @Value("${payments.processor.retry.initial-interval:1s}") Duration initial,
                                             @Value("${payments.processor.retry.multiplier:2}") double multiplier,
                                             @Value("${payments.processor.retry.max-interval:10s}") Duration maxInterval,
                                             @Value("${payments.processor.retry.max-elapsed:30s}") Duration maxElapsed) {
        // Mismo número de partición en la DLT: el orden por transacción se conserva también ahí
        DeadLetterPublishingRecoverer toDlt = new DeadLetterPublishingRecoverer(kafka,
                (record, error) -> new TopicPartition(topics.transactionCreatedDlt(), record.partition()));

        ConsumerRecordRecoverer recoverer = (record, error) -> {
            toDlt.accept(record, error);
            log.error("Message {}-{}@{} sent to {}: {}", record.topic(), record.partition(), record.offset(),
                    topics.transactionCreatedDlt(), rootMessage(error));
            if (causedBy(error, GatewayUnavailableException.class)) {
                String transactionId = TransactionCreatedListener.transactionId(record);
                log.warn("Transaction {} given up after retries: {}", transactionId, saga.giveUp(transactionId));
            }
        };

        ExponentialBackOff backOff = new ExponentialBackOff(initial.toMillis(), multiplier);
        backOff.setMaxInterval(maxInterval.toMillis());
        backOff.setMaxElapsedTime(maxElapsed.toMillis());

        DefaultErrorHandler errorHandler = new DefaultErrorHandler(recoverer, backOff);
        errorHandler.addNotRetryableExceptions(IllegalArgumentException.class, TransactionNotFoundException.class);
        return errorHandler;
    }

    private static boolean causedBy(Throwable error, Class<? extends Throwable> type) {
        for (Throwable t = error; t != null; t = t.getCause()) {
            if (type.isInstance(t)) {
                return true;
            }
        }
        return false;
    }

    private static String rootMessage(Throwable error) {
        Throwable root = error;
        while (root.getCause() != null) {
            root = root.getCause();
        }
        return root.getClass().getSimpleName() + ": " + root.getMessage();
    }
}
