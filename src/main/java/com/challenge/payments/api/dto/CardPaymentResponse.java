package com.challenge.payments.api.dto;

import com.challenge.payments.domain.model.TransactionStatus;
import com.challenge.payments.domain.model.TransactionType;
import java.math.BigDecimal;
import java.time.Instant;

/** Formato del ejemplo 9.1 del enunciado, más el campo type. */
public record CardPaymentResponse(
        TransactionType type,
        String paymentId,
        String cardId,
        String userId,
        BigDecimal amount,
        String currency,
        TransactionStatus status,
        Instant createdAt,
        MerchantDto merchant,
        int mccCode) implements TransactionResponse {
}
