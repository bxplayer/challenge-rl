package com.challenge.payments.domain.exception;

/**
 * Base de los errores de dominio: representan un request que viola una regla de negocio.
 * Cualquier otra excepción es un error interno.
 */
public abstract class DomainException extends RuntimeException {

    protected DomainException(String message) {
        super(message);
    }
}
