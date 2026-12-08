package com.challenge.payments.api.dto;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import java.math.BigDecimal;

/**
 * Body de POST /transactions. Jackson elige la clase concreta según el campo "type".
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, include = JsonTypeInfo.As.PROPERTY, property = "type")
@JsonSubTypes({
        @JsonSubTypes.Type(value = CardPaymentRequest.class, name = "CARD"),
        @JsonSubTypes.Type(value = BankTransferRequest.class, name = "BANK_TRANSFER"),
        @JsonSubTypes.Type(value = P2PTransferRequest.class, name = "P2P")
})
public sealed interface CreateTransactionRequest
        permits CardPaymentRequest, BankTransferRequest, P2PTransferRequest {

    BigDecimal amount();

    String currency();
}
