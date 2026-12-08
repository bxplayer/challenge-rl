package com.challenge.payments.application.notification;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import com.challenge.payments.domain.event.TransactionStatusChanged;
import com.challenge.payments.domain.model.TransactionStatus;
import com.challenge.payments.domain.model.TransactionType;
import com.challenge.payments.domain.port.StatusNotifier;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class StatusChangedHandlerTest {

    private final StatusNotifier notifier = mock(StatusNotifier.class);
    private final StatusChangedHandler handler = new StatusChangedHandler(notifier);

    private static TransactionStatusChanged change(TransactionType type, String owner, String counterparty) {
        return new TransactionStatusChanged(UUID.randomUUID(), "tx-1", type, owner, counterparty,
                TransactionStatus.PROCESSING, TransactionStatus.COMPLETED, Instant.parse("2024-10-15T10:20:00Z"));
    }

    @Test
    void aP2PIsNotifiedToTheSenderAndTheRecipient() {
        TransactionStatusChanged change = change(TransactionType.P2P, "113411", "113412");

        handler.handle(change);

        verify(notifier).notify("113411", change);
        verify(notifier).notify("113412", change);
        verifyNoMoreInteractions(notifier);
    }

    @Test
    void aCardPaymentIsNotifiedOnlyToItsOwner() {
        TransactionStatusChanged change = change(TransactionType.CARD, "113411", null);

        handler.handle(change);

        verify(notifier).notify("113411", change);
        verifyNoMoreInteractions(notifier);
    }
}
