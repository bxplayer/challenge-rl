package com.challenge.payments.domain.port;

import com.challenge.payments.domain.event.TransactionStatusChanged;

/**
 * Puerto de salida: avisar en tiempo real a un usuario que una de sus transacciones cambió de estado.
 * Es "mejor esfuerzo": si el usuario no está conectado no pasa nada, y el estado siempre se puede consultar
 * con un GET. Hoy lo implementa SSE.
 */
public interface StatusNotifier {

    void notify(String userId, TransactionStatusChanged change);
}
