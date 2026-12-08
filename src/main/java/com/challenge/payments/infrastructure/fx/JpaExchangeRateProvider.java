package com.challenge.payments.infrastructure.fx;

import com.challenge.payments.domain.model.ExchangeRate;
import com.challenge.payments.domain.port.ExchangeRateProvider;
import java.util.Currency;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Adaptador de {@link ExchangeRateProvider}: lee la tabla fx_rates, una fila por moneda contra USD.
 * Es una tabla chica y muy leída, así que Postgres la tiene siempre en memoria; si algún día el proveedor fuera un
 * servicio externo lento, acá iría un caché.
 */
@Component
class JpaExchangeRateProvider implements ExchangeRateProvider {

    private static final Currency USD = Currency.getInstance("USD");

    private final FxRateJpaRepository rates;

    JpaExchangeRateProvider(FxRateJpaRepository rates) {
        this.rates = rates;
    }

    @Override
    public Optional<ExchangeRate> usdRate(Currency currency) {
        return rates.findById(currency.getCurrencyCode())
                .map(row -> new ExchangeRate(USD, currency, row.getRatePerUsd(), row.getPublishedAt()));
    }
}
