package com.challenge.payments.application.notification;

import com.challenge.payments.domain.event.TransactionStatusChanged;
import com.challenge.payments.domain.port.StatusNotifier;
import org.springframework.stereotype.Service;

/**
 * Caso de uso: avisar en tiempo real un cambio de estado a quienes les importa. Al dueño siempre y, en un P2P,
 * también al receptor (le está por llegar plata).
 */
@Service
public class StatusChangedHandler {

    private final StatusNotifier notifier;

    public StatusChangedHandler(StatusNotifier notifier) {
        this.notifier = notifier;
    }

    public void handle(TransactionStatusChanged change) {
        notifier.notify(change.userId(), change);
        if (change.counterpartyId() != null && !change.counterpartyId().equals(change.userId())) {
            notifier.notify(change.counterpartyId(), change);
        }
    }
}
