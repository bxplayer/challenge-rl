package com.challenge.payments.api.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

public record CardPaymentRequest(
        @NotBlank @Size(max = 64) String cardId,
        @NotBlank @Size(max = 64) String userId,
        @NotNull @Positive @Digits(integer = 15, fraction = 4) BigDecimal amount,
        @NotNull @Pattern(regexp = "[A-Z]{3}", message = "must be an ISO 4217 code (e.g. USD)") String currency,
        @NotNull @Valid MerchantDto merchant,
        @NotNull @Min(0) @Max(9999) Integer mccCode) implements CreateTransactionRequest {
}
