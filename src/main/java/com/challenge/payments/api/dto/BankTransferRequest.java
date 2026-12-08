package com.challenge.payments.api.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

public record BankTransferRequest(
        @NotBlank @Size(max = 64) String userId,
        @NotNull @Positive @Digits(integer = 15, fraction = 4) BigDecimal amount,
        @NotNull @Pattern(regexp = "[A-Z]{3}", message = "must be an ISO 4217 code (e.g. USD)") String currency,
        @NotBlank @Size(max = 64) String bankCode,
        @NotBlank @Size(max = 64) String recipientAccount) implements CreateTransactionRequest {
}
