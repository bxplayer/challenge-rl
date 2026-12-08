package com.challenge.payments.api.sse;

import static org.assertj.core.api.Assertions.assertThat;

import com.challenge.payments.domain.event.TransactionStatusChanged;
import com.challenge.payments.domain.model.TransactionStatus;
import com.challenge.payments.domain.model.TransactionType;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

class SseEmitterRegistryTest {

    /** Un emisor que anota lo que se le envía, o falla si el cliente "se fue". */
    static class RecordingEmitter extends SseEmitter {
        final List<String> sent = new ArrayList<>();
        boolean gone;

        RecordingEmitter(long timeout) {
            super(timeout);
        }

        @Override
        public void send(SseEventBuilder builder) throws IOException {
            if (gone) {
                throw new IOException("Broken pipe");
            }
            StringBuilder text = new StringBuilder();
            builder.build().forEach(part -> text.append(part.getData()));
            sent.add(text.toString());
        }
    }

    private final List<RecordingEmitter> created = new ArrayList<>();
    private final SseEmitterRegistry registry = new SseEmitterRegistry(Duration.ofMinutes(30), timeout -> {
        RecordingEmitter emitter = new RecordingEmitter(timeout);
        created.add(emitter);
        return emitter;
    });

    private static TransactionStatusChanged change(String userId) {
        return new TransactionStatusChanged(UUID.randomUUID(), "tx-1", TransactionType.CARD, userId, null,
                TransactionStatus.PROCESSING, TransactionStatus.COMPLETED, Instant.parse("2024-10-15T10:20:00Z"));
    }

    @Test
    void aNewConnectionReceivesConnectedFirst() {
        registry.subscribe("113411");

        assertThat(created.get(0).sent).singleElement().asString()
                .contains("event:connected").contains("113411");
    }

    @Test
    void everyOpenTabOfTheUserReceivesTheChange() {
        registry.subscribe("113411");
        registry.subscribe("113411");
        TransactionStatusChanged change = change("113411");

        registry.notify("113411", change);

        assertThat(registry.connections("113411")).isEqualTo(2);
        assertThat(created).allSatisfy(emitter -> assertThat(emitter.sent).hasSize(2).last().asString()
                .contains("id:" + change.eventId()).contains("event:status-changed"));
    }

    @Test
    void otherUsersDoNotReceiveIt() {
        registry.subscribe("113411");
        registry.subscribe("113412");

        registry.notify("113411", change("113411"));

        assertThat(created.get(1).sent).hasSize(1); // solo el "connected"
    }

    @Test
    void notifyingAUserWithoutConnectionsDoesNothing() {
        registry.notify("nobody", change("nobody"));

        assertThat(registry.connections("nobody")).isZero();
    }

    @Test
    void aBrokenConnectionIsDroppedWithoutAffectingTheOthers() {
        registry.subscribe("113411");
        registry.subscribe("113411");
        created.get(0).gone = true;

        registry.notify("113411", change("113411"));

        assertThat(registry.connections("113411")).isEqualTo(1);
        assertThat(created.get(1).sent).hasSize(2);
    }

    @Test
    void theHeartbeatDetectsClientsThatLeftWithoutClosing() {
        registry.subscribe("113411");
        created.get(0).gone = true;

        registry.heartbeat();

        assertThat(registry.connections("113411")).isZero();
    }

    @Test
    void theHeartbeatIsACommentThatClientsIgnore() {
        registry.subscribe("113411");

        registry.heartbeat();

        assertThat(created.get(0).sent).last().asString().startsWith(":ping");
    }
}
