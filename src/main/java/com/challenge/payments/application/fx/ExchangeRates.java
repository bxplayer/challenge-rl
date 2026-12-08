package com.challenge.payments.application.fx;

import com.challenge.payments.domain.exception.ExchangeRateNotAvailableException;
import com.challenge.payments.domain.model.ExchangeRate;
import com.challenge.payments.domain.model.FxQuote;
import com.challenge.payments.domain.model.Money;
import com.challenge.payments.domain.port.ExchangeRateProvider;
import java.util.Currency;
import org.springframework.stereotype.Service;

/**
 * Arma la tasa entre dos monedas cualesquiera a partir de las tasas contra USD:
 * <ul>
 *   <li>USD → EUR: la tasa directa.</li>
 *   <li>EUR → USD: la inversa de USD → EUR.</li>
 *   <li>EUR → ARS: cruzada por USD (EUR → USD → ARS).</li>
 * </ul>
 */
@Service
public class ExchangeRates {

    static final Currency PIVOT = Currency.getInstance("USD");

    private final ExchangeRateProvider provider;

    public ExchangeRates(ExchangeRateProvider provider) {
        this.provider = provider;
    }

    /** La tasa from → to; lanza ExchangeRateNotAvailableException si falta la cotización de alguna moneda. */
    public ExchangeRate between(Currency from, Currency to) {
        if (from.equals(to)) {
            // Error de programación: quien llama decide antes si hace falta convertir
            throw new IllegalArgumentException("no conversion needed for " + from.getCurrencyCode());
        }
        if (from.equals(PIVOT)) {
            return usdRate(from, to, to);
        }
        ExchangeRate toUsd = usdRate(from, to, from).inverse();
        return to.equals(PIVOT) ? toUsd : toUsd.then(usdRate(from, to, to));
    }

    /** Congela la conversión de un monto a la moneda de la cuenta. */
    public FxQuote quote(Money requested, Currency accountCurrency) {
        return FxQuote.of(requested, between(requested.currency(), accountCurrency));
    }

    private ExchangeRate usdRate(Currency from, Currency to, Currency needed) {
        return provider.usdRate(needed).orElseThrow(
                () -> new ExchangeRateNotAvailableException(from.getCurrencyCode(), to.getCurrencyCode()));
    }
}
