package com.challenge.payments.api.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.challenge.payments.domain.model.TransactionStatus;
import com.challenge.payments.domain.model.TransactionType;
import java.math.BigDecimal;
import java.time.Instant;

/** Formato del ejemplo 9.2 del enunciado, más el campo type y el bloque opcional fx. */
public record BankTransferResponse(
        TransactionType type,
        String transactionId,
        String userId,
        BigDecimal amount,
        String currency,
        TransactionStatus status,
        Instant createdAt,
        String bankCode,
        String recipientAccount,
        // Solo si se cobra convertido desde otra moneda; los campos del enunciado no cambian
        @JsonInclude(JsonInclude.Include.NON_NULL) FxDto fx) implements TransactionResponse {
}
