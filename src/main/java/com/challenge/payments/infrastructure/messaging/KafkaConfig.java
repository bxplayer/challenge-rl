package com.challenge.payments.infrastructure.messaging;

import com.challenge.payments.infrastructure.persistence.OutboxEventJpaRepository;
import java.time.Clock;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Kafka en la app. El productor y el consumidor los arma Spring Boot con spring.kafka en application.yml;
 * acá se registran los nombres de los topics y el relay del outbox. Los topics no los crea la app: los crea
 * kafka-init en docker-compose, con sus particiones, para que un nombre mal escrito falle en lugar de crear un
 * topic nuevo.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(KafkaTopics.class)
@EnableScheduling
class KafkaConfig {

    @Bean
    OutboxRelay outboxRelay(OutboxEventJpaRepository outbox, TransactionTemplate dbTransaction, KafkaTemplate<String, String> kafka,
                            KafkaTopics topics, Clock clock,
                            @Value("${payments.outbox.relay.batch-size:100}") int batchSize,
                            @Value("${payments.outbox.relay.send-timeout:10s}") Duration sendTimeout) {
        return new OutboxRelay(outbox, dbTransaction, kafka, topics, clock, batchSize, sendTimeout.toMillis());
    }
}
