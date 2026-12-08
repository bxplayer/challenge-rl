package com.challenge.payments.domain.exception;

/** Datos inválidos: un campo faltante, un monto no permitido, una moneda inexistente. */
public class DomainValidationException extends DomainException {

    public DomainValidationException(String message) {
        super(message);
    }
}
