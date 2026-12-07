package com.challenge.payments.domain.model;

import com.challenge.payments.domain.exception.DomainValidationException;
import java.math.BigDecimal;
import java.util.Currency;

public record Money(BigDecimal amount, Currency currency) {

    public Money {
        Require.notNull(amount, "amount");
        Require.notNull(currency, "currency");
        Require.isTrue(amount.signum() > 0, "amount must be greater than zero");
        int maxDecimals = currency.getDefaultFractionDigits();
        // Códigos ISO que no son dinero (oro XAU, derechos especiales XDR...)
        Require.isTrue(maxDecimals >= 0, "unsupported currency: " + currency.getCurrencyCode());
        Require.isTrue(amount.stripTrailingZeros().scale() <= maxDecimals,
                "%s allows at most %d decimals".formatted(currency.getCurrencyCode(), maxDecimals));
        // Escala fija por moneda: 100 USD se guarda como 100.00
        amount = amount.setScale(maxDecimals);
    }

    public static Money of(BigDecimal amount, String currencyCode) {
        return new Money(amount, toCurrency(currencyCode));
    }

    private static Currency toCurrency(String code) {
        Require.notNull(code, "currency");
        try {
            return Currency.getInstance(code);
        } catch (IllegalArgumentException e) {
            throw new DomainValidationException("invalid ISO 4217 currency: " + code);
        }
    }
}
