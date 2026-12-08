package com.challenge.payments.infrastructure.config;

import java.time.Clock;
import java.time.Duration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class ClockConfig {

    /**
     * Reloj UTC con precisión de microsegundos, la misma que TIMESTAMPTZ en PostgreSQL:
     * así una fecha leída de la base es idéntica a la que se guardó.
     */
    @Bean
    Clock clock() {
        return Clock.tick(Clock.systemUTC(), Duration.ofNanos(1_000));
    }
}
