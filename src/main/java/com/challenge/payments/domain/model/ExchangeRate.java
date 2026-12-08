package com.challenge.payments.domain.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Currency;

/**
 * Cuántas unidades de {@code to} vale una unidad de {@code from}, según una cotización publicada en un momento.
 * <p>
 * Se guardan solo las tasas contra una moneda pivote (USD): las demás se calculan con {@link #inverse()} y
 * {@link #then(ExchangeRate)}. Con N monedas alcanza con N tasas, en lugar de N².
 *
 * @param publishedAt cuándo se publicó la cotización (no cuándo se consultó): queda auditada en el pago
 */
public record ExchangeRate(Currency from, Currency to, BigDecimal rate, Instant publishedAt) {

    /** Decimales de una tasa calculada (inversa o cruzada): sobra precisión para cualquier monto real. */
    static final int RATE_SCALE = 12;

    public ExchangeRate {
        Require.notNull(from, "from");
        Require.notNull(to, "to");
        Require.notNull(rate, "rate");
        Require.notNull(publishedAt, "published_at");
        Require.isTrue(!from.equals(to), "an exchange rate needs two different currencies");
        Require.isTrue(rate.signum() > 0, "rate must be greater than zero");
    }

    public static ExchangeRate of(String from, String to, String rate, Instant publishedAt) {
        return new ExchangeRate(Money.toCurrency(from), Money.toCurrency(to), new BigDecimal(rate), publishedAt);
    }

    /** La misma cotización en sentido contrario: si 1 USD = 0,92 EUR, entonces 1 EUR = 1/0,92 USD. */
    public ExchangeRate inverse() {
        return new ExchangeRate(to, from, BigDecimal.ONE.divide(rate, RATE_SCALE, RoundingMode.HALF_EVEN),
                publishedAt);
    }

    /**
     * Encadena dos tasas pasando por la moneda del medio: EUR→USD seguida de USD→ARS da EUR→ARS.
     * Vale la fecha de la más vieja de las dos, porque la cruzada es tan vieja como su dato más viejo.
     */
    public ExchangeRate then(ExchangeRate next) {
        Require.notNull(next, "next");
        Require.isTrue(to.equals(next.from), "cannot chain %s->%s with %s->%s".formatted(
                from.getCurrencyCode(), to.getCurrencyCode(), next.from.getCurrencyCode(), next.to.getCurrencyCode()));
        Instant older = publishedAt.isBefore(next.publishedAt) ? publishedAt : next.publishedAt;
        return new ExchangeRate(from, next.to,
                rate.multiply(next.rate).setScale(RATE_SCALE, RoundingMode.HALF_EVEN), older);
    }
}
