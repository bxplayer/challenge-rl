package com.challenge.payments.domain.port;

import com.challenge.payments.domain.model.Money;
import com.challenge.payments.domain.model.OperationReference;

/**
 * Puerto de salida: la red de transferencias bancarias.
 * Puede lanzar {@link GatewayUnavailableException}.
 */
public interface BankNetwork {

    /** Envía el dinero a la cuenta destino. Rechazado: cuenta inexistente, banco inválido... */
    GatewayResult send(OperationReference reference, String bankCode, String recipientAccount, Money amount);
}
