package com.challenge.payments.infrastructure.gateway;

import com.challenge.payments.domain.model.OperationReference;
import com.challenge.payments.domain.port.GatewayResult;
import com.challenge.payments.domain.port.GatewayUnavailableException;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import java.net.http.HttpClient;
import java.util.function.Function;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/**
 * Llamada HTTP a un sistema externo, con la traducción de la respuesta al dominio:
 * <ul>
 *   <li>2xx → {@link GatewayResult.Approved} con el id que devolvió el sistema</li>
 *   <li>4xx → {@link GatewayResult.Declined}: rechazo de negocio, reintentar no sirve</li>
 *   <li>5xx, timeout o conexión fallida → {@link GatewayUnavailableException}: temporal; la reintenta el consumer,
 *   que vuelve a correr la saga con espera creciente</li>
 * </ul>
 * Cada llamada pasa por un circuit breaker propio de cada sistema: si la mayoría de las llamadas recientes fallan,
 * el circuito se abre y las siguientes fallan al instante, sin ocupar un hilo esperando timeouts, hasta que pasa el
 * tiempo de espera y se prueba de nuevo.
 */
final class GatewayHttp {

    static final String IDEMPOTENCY_KEY = "Idempotency-Key";

    private final RestClient client;
    private final String system;
    private final CircuitBreaker circuitBreaker;

    GatewayHttp(GatewayProperties.Endpoint endpoint, GatewayProperties.Resilience resilience, String system) {
        HttpClient httpClient = HttpClient.newBuilder()
                // HTTP/1.1 explícito: por defecto el cliente del JDK intenta pasar a HTTP/2 sobre HTTP plano (h2c),
                // y muchos servidores (WireMock incluido) cancelan esos streams con RST_STREAM
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(endpoint.connectTimeout())
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(endpoint.readTimeout());
        this.client = RestClient.builder()
                .baseUrl(endpoint.baseUrl().toString())
                .requestFactory(requestFactory)
                .build();
        this.system = system;
        this.circuitBreaker = CircuitBreaker.of(system, CircuitBreakerConfig.custom()
                // Solo cuenta como falla lo temporal: un rechazo (Declined) es una respuesta normal del sistema
                .recordExceptions(GatewayUnavailableException.class)
                .slidingWindowType(CircuitBreakerConfig.SlidingWindowType.COUNT_BASED)
                .slidingWindowSize(resilience.slidingWindowSize())
                .minimumNumberOfCalls(resilience.slidingWindowSize())
                .failureRateThreshold(resilience.failureRateThreshold())
                .waitDurationInOpenState(resilience.openDuration())
                .permittedNumberOfCallsInHalfOpenState(2)
                .build());
    }

    /** POST con la referencia como Idempotency-Key; idOf extrae el id del body de una respuesta 2xx. */
    <R> GatewayResult post(String path, OperationReference reference, Object body, Class<R> responseType,
                           Function<R, String> idOf) {
        try {
            return circuitBreaker.executeSupplier(() -> callOnce(path, reference, body, responseType, idOf));
        } catch (CallNotPermittedException e) {
            // El circuito está abierto: la llamada ni se hizo. Para la saga es un sistema no disponible más
            throw new GatewayUnavailableException("%s circuit is open: failing fast".formatted(system), e);
        }
    }

    private <R> GatewayResult callOnce(String path, OperationReference reference, Object body, Class<R> responseType,
                                       Function<R, String> idOf) {
        try {
            R response = client.post()
                    .uri(path)
                    .contentType(MediaType.APPLICATION_JSON)
                    .header(IDEMPOTENCY_KEY, reference.value())
                    .body(body)
                    .retrieve()
                    .body(responseType);
            return new GatewayResult.Approved(idOf.apply(response));
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().is4xxClientError()) {
                return new GatewayResult.Declined(reasonOf(e));
            }
            throw new GatewayUnavailableException(
                    "%s answered %d for %s".formatted(system, e.getStatusCode().value(), reference), e);
        } catch (ResourceAccessException e) {
            // Timeout o no se pudo conectar
            throw new GatewayUnavailableException("%s did not respond for %s".formatted(system, reference), e);
        }
    }

    private static String reasonOf(RestClientResponseException e) {
        try {
            ErrorBody body = e.getResponseBodyAs(ErrorBody.class);
            if (body != null && body.reason() != null && !body.reason().isBlank()) {
                return body.reason();
            }
        } catch (RuntimeException ignored) {
            // El body no tenía el formato esperado: se usa el status
        }
        return "declined with HTTP " + e.getStatusCode().value();
    }

    record ErrorBody(@JsonProperty("reason") String reason) {
    }
}
