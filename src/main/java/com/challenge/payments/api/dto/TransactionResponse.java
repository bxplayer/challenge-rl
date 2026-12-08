package com.challenge.payments.api.dto;

import com.challenge.payments.domain.model.TransactionStatus;
import com.challenge.payments.domain.model.TransactionType;

/**
 * Respuesta con el formato de los ejemplos del enunciado: cada tipo con su propio id y sus campos.
 */
public sealed interface TransactionResponse
        permits CardPaymentResponse, BankTransferResponse, P2PTransferResponse {

    TransactionType type();

    TransactionStatus status();
}
