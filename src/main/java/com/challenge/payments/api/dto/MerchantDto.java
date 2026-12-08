package com.challenge.payments.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record MerchantDto(
        @NotBlank @Size(max = 255) String name,
        @NotBlank @Size(max = 64) String merchantId) {
}
