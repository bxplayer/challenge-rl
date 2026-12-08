package com.challenge.payments.api.sse;

import com.challenge.payments.domain.event.TransactionStatusChanged;
import com.challenge.payments.domain.port.StatusNotifier;
import java.io.IOException;
import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongFunction;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Las conexiones SSE abiertas en esta instancia, por usuario (un usuario puede tener varias pestañas).
 * <ul>
 *   <li>Una conexión se quita sola al cerrarse, vencer o fallar: no se acumulan conexiones muertas.</li>
 *   <li>Si falla un envío, se descarta esa conexión y se sigue con las demás: un cliente caído no frena a otros.</li>
 *   <li>Cada tanto manda un comentario ({@code : ping}) para que proxies y balanceadores no corten la conexión
 *       por inactividad. Además, así se detectan los clientes que se fueron sin avisar.</li>
 * </ul>
 * Está en memoria: cada instancia conoce solo sus conexiones. Por eso el notifier recibe los cambios por broadcast.
 */
@Component
public class SseEmitterRegistry implements StatusNotifier {

    static final String CONNECTED = "connected";
    static final String STATUS_CHANGED = "status-changed";

    private static final Logger log = LoggerFactory.getLogger(SseEmitterRegistry.class);

    private final Map<String, Set<SseEmitter>> emitters = new ConcurrentHashMap<>();
    private final long timeoutMillis;
    private final LongFunction<SseEmitter> emitterFactory;

    @Autowired
    SseEmitterRegistry(@Value("${payments.sse.timeout:30m}") Duration timeout) {
        this(timeout, SseEmitter::new);
    }

    /** Para los tests: permite usar emisores que registran o fallan los envíos. */
    SseEmitterRegistry(Duration timeout, LongFunction<SseEmitter> emitterFactory) {
        this.timeoutMillis = timeout.toMillis();
        this.emitterFactory = emitterFactory;
    }

    /** Abre una conexión para el usuario y le manda el evento "connected". */
    public SseEmitter subscribe(String userId) {
        SseEmitter emitter = emitterFactory.apply(timeoutMillis);
        emitters.computeIfAbsent(userId, id -> ConcurrentHashMap.newKeySet()).add(emitter);
        emitter.onCompletion(() -> remove(userId, emitter));
        emitter.onTimeout(() -> {
            remove(userId, emitter);
            // Al vencer se cierra la respuesta; el navegador (EventSource) se reconecta solo
            emitter.complete();
        });
        emitter.onError(error -> remove(userId, emitter));
        send(userId, emitter, SseEmitter.event().name(CONNECTED).data("{\"user_id\":\"" + userId + "\"}",
                MediaType.APPLICATION_JSON));
        return emitter;
    }

    @Override
    public void notify(String userId, TransactionStatusChanged change) {
        Set<SseEmitter> connections = emitters.get(userId);
        if (connections == null) {
            return; // no está conectado en esta instancia
        }
        for (SseEmitter emitter : connections) {
            // El event_id como id del evento: el cliente puede descartar un aviso repetido
            send(userId, emitter, SseEmitter.event().id(change.eventId().toString()).name(STATUS_CHANGED)
                    .data(StatusChangeEvent.of(change), MediaType.APPLICATION_JSON));
        }
    }

    @Scheduled(fixedDelayString = "${payments.sse.heartbeat:15s}")
    void heartbeat() {
        emitters.forEach((userId, connections) -> connections.forEach(
                emitter -> send(userId, emitter, SseEmitter.event().comment("ping"))));
    }

    /** Cuántas conexiones abiertas tiene el usuario en esta instancia. */
    public int connections(String userId) {
        Set<SseEmitter> connections = emitters.get(userId);
        return connections == null ? 0 : connections.size();
    }

    private void send(String userId, SseEmitter emitter, SseEmitter.SseEventBuilder event) {
        try {
            emitter.send(event);
        } catch (IOException | IllegalStateException e) {
            // El cliente se fue o la conexión ya estaba cerrada: se descarta solo esta conexión
            log.debug("Dropping SSE connection of user {}: {}", userId, e.getMessage());
            remove(userId, emitter);
            emitter.completeWithError(e);
        }
    }

    private void remove(String userId, SseEmitter emitter) {
        emitters.computeIfPresent(userId, (id, connections) -> {
            connections.remove(emitter);
            return connections.isEmpty() ? null : connections;
        });
    }
}
