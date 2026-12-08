package com.challenge.payments.domain.model;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * La conversión congelada de un pago: cuánto se pidió, cuánto sale de la cuenta, con qué tasa y de cuándo era esa
 * tasa. Se calcula una sola vez, al crear la transacción, y se guarda con ella: el débito y una eventual devolución
 * usan exactamente el mismo monto aunque la cotización cambie después, y queda auditado con qué tasa se cobró.
 *
 * @param requested     el monto del pago, en la moneda que pidió el cliente
 * @param charged       lo que sale de la cuenta, en la moneda de la cuenta
 * @param rate          la tasa usada (requested.currency → charged.currency)
 * @param ratePublishedAt cuándo se publicó esa tasa
 */
public record FxQuote(Money requested, Money charged, BigDecimal rate, Instant ratePublishedAt) {

    public FxQuote {
        Require.notNull(requested, "requested");
        Require.notNull(charged, "charged");
        Require.notNull(rate, "rate");
        Require.notNull(ratePublishedAt, "rate_published_at");
        Require.isTrue(!requested.currency().equals(charged.currency()),
                "a conversion needs two different currencies");
    }

    /** Convierte el monto con la tasa y la congela junto con su fecha de publicación. */
    public static FxQuote of(Money requested, ExchangeRate rate) {
        Require.notNull(requested, "requested");
        Require.notNull(rate, "rate");
        return new FxQuote(requested, requested.convert(rate), rate.rate(), rate.publishedAt());
    }
}
