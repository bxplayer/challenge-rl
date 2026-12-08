package com.challenge.payments.infrastructure.gateway;

import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Dónde están los sistemas externos, cuánto esperarlos y cuándo dejar de llamarlos (prefijo payments.gateways en
 * application.yml).
 */
@ConfigurationProperties(prefix = "payments.gateways")
public record GatewayProperties(Endpoint cardNetwork, Endpoint bankNetwork, Resilience resilience) {

    /**
     * @param connectTimeout cuánto esperar para abrir la conexión
     * @param readTimeout    cuánto esperar la respuesta: sin límite, una red colgada retiene el hilo para siempre
     */
    public record Endpoint(URI baseUrl, Duration connectTimeout, Duration readTimeout) {
    }

    /**
     * Circuit breaker de cada red. No hay reintentos acá: un sistema que no responde se reintenta en el consumer,
     * que vuelve a correr la saga con espera creciente.
     *
     * @param failureRateThreshold  porcentaje de llamadas fallidas que abre el circuito
     * @param slidingWindowSize     cuántas llamadas recientes se miran para calcular ese porcentaje
     * @param openDuration          cuánto queda abierto el circuito (fallando rápido) antes de probar de nuevo
     */
    public record Resilience(float failureRateThreshold, int slidingWindowSize, Duration openDuration) {
    }
}
