package com.challenge.payments.application.payment;

import com.challenge.payments.domain.port.GatewayResult;

/** Una operación contra un sistema externo. Puede lanzar GatewayUnavailableException si no hay respuesta. */
@FunctionalInterface
public interface StepAction {

    GatewayResult execute(StepContext context);
}
