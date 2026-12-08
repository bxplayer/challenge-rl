package com.challenge.payments.domain.port;

import com.challenge.payments.domain.event.DomainEvent;

/**
 * Puerto de salida: guarda eventos para publicarlos después. Se llama dentro de la misma
 * transacción que el cambio que los origina, así el evento existe si y solo si el cambio existe.
 */
public interface OutboxRepository {

    void append(DomainEvent event);
}
