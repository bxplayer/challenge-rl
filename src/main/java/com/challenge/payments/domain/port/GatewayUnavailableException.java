package com.challenge.payments.domain.port;

/**
 * El sistema externo no respondió (timeout, red caída, error 5xx). Es temporal: la operación se puede reintentar,
 * y como cada llamada lleva una referencia única, un reintento no la duplica.
 */
public class GatewayUnavailableException extends RuntimeException {

    public GatewayUnavailableException(String message) {
        super(message);
    }

    public GatewayUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
