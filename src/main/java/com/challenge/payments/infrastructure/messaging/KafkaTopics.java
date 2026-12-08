package com.challenge.payments.infrastructure.messaging;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Nombres de los topics (payments.kafka.topics en application.yml). Viven en la configuración y no en el código
 * para que cada entorno pueda usar los suyos.
 */
@ConfigurationProperties("payments.kafka.topics")
public record KafkaTopics(String transactionCreated, String statusChanged, String transactionCreatedDlt) {
}
