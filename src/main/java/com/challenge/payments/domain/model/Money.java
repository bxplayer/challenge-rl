package com.challenge.payments.domain.model;

import com.challenge.payments.domain.exception.DomainValidationException;
import java.math.BigDecimal;
import java.math.RoundingMode;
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

    /**
     * Convierte a la moneda de destino de la tasa, con los decimales de esa moneda y redondeo bancario
     * (HALF_EVEN: un 5 exacto va al par más cercano, así el redondeo no sesga hacia arriba al acumular operaciones).
     */
    public Money convert(ExchangeRate rate) {
        Require.notNull(rate, "rate");
        Require.isTrue(rate.from().equals(currency), "cannot convert %s with a %s->%s rate".formatted(
                currency.getCurrencyCode(), rate.from().getCurrencyCode(), rate.to().getCurrencyCode()));
        BigDecimal converted = amount.multiply(rate.rate())
                .setScale(rate.to().getDefaultFractionDigits(), RoundingMode.HALF_EVEN);
        Require.isTrue(converted.signum() > 0, "%s %s is too small to convert to %s".formatted(
                amount.toPlainString(), currency.getCurrencyCode(), rate.to().getCurrencyCode()));
        return new Money(converted, rate.to());
    }

    /** Moneda ISO 4217 a partir de su código; un código inválido es un error de validación. */
    static Currency toCurrency(String code) {
        Require.notNull(code, "currency");
        try {
            return Currency.getInstance(code);
        } catch (IllegalArgumentException e) {
            throw new DomainValidationException("invalid ISO 4217 currency: " + code);
        }
    }
}
