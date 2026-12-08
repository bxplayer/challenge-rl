package com.challenge.payments.domain.port;

import com.challenge.payments.domain.model.Merchant;
import com.challenge.payments.domain.model.Money;
import com.challenge.payments.domain.model.OperationReference;

/**
 * Puerto de salida: la red de tarjetas. Un pago con tarjeta se hace en dos pasos: autorizar (reservar el monto
 * en la tarjeta) y capturar (cobrarlo). Si la captura falla, se anula la autorización para liberar la reserva.
 * Todos los métodos pueden lanzar {@link GatewayUnavailableException}.
 */
public interface CardNetwork {

    /** Aprobado: la referencia es el id de la autorización. */
    GatewayResult authorize(OperationReference reference, String cardId, Money amount, Merchant merchant,
                            int mccCode);

    GatewayResult capture(OperationReference reference, String authorizationId, Money amount);

    GatewayResult voidAuthorization(OperationReference reference, String authorizationId);
}
