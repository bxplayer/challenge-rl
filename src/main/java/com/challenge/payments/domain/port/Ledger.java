package com.challenge.payments.domain.port;

import com.challenge.payments.domain.model.Money;
import com.challenge.payments.domain.model.OperationReference;

/**
 * Puerto de salida: el libro de saldos de los usuarios. Los movimientos no se borran: una devolución es un
 * movimiento nuevo que compensa a otro. Puede lanzar {@link GatewayUnavailableException}.
 */
public interface Ledger {

    /** Saca dinero de la cuenta del usuario. Rechazado: fondos insuficientes. */
    GatewayResult debit(OperationReference reference, String userId, Money amount);

    /** Pone dinero en la cuenta del usuario. Rechazado: cuenta inexistente o bloqueada. */
    GatewayResult credit(OperationReference reference, String userId, Money amount);

    /** Devuelve un débito anterior (compensación). debitReference es la referencia que devolvió el débito. */
    GatewayResult refund(OperationReference reference, String debitReference, String userId, Money amount);
}
