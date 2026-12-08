package com.challenge.payments.domain.exception;

/** No hay cotización para convertir entre dos monedas: el pago se rechaza. */
public class ExchangeRateNotAvailableException extends DomainException {

    public ExchangeRateNotAvailableException(String from, String to) {
        super("No exchange rate available for %s->%s".formatted(from, to));
    }
}
