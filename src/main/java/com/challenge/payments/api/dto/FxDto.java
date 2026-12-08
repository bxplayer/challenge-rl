package com.challenge.payments.api.dto;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * La conversión congelada al crear el pago: lo que sale de la cuenta del usuario y con qué tasa.
 * Solo aparece cuando el pago se cobra desde una cuenta en otra moneda.
 *
 * @param rate la tasa aplicada: charged_amount = amount × rate (redondeado a los decimales de la moneda)
 */
public record FxDto(BigDecimal chargedAmount, String chargedCurrency, BigDecimal rate, Instant ratePublishedAt) {
}
