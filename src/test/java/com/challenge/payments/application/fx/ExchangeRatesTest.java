package com.challenge.payments.application.fx;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.challenge.payments.domain.exception.ExchangeRateNotAvailableException;
import com.challenge.payments.domain.model.ExchangeRate;
import com.challenge.payments.domain.model.FxQuote;
import com.challenge.payments.domain.model.Money;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Currency;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class ExchangeRatesTest {

    private static final Instant NOW = Instant.parse("2024-10-15T10:20:00Z");
    private static final Currency USD = Currency.getInstance("USD");
    private static final Currency EUR = Currency.getInstance("EUR");
    private static final Currency ARS = Currency.getInstance("ARS");
    private static final Currency BRL = Currency.getInstance("BRL");

    // Proveedor en memoria: solo tasas contra USD, como la tabla fx_rates
    private final Map<Currency, ExchangeRate> usdRates = new HashMap<>(Map.of(
            EUR, ExchangeRate.of("USD", "EUR", "0.92", NOW.minusSeconds(60)),
            ARS, ExchangeRate.of("USD", "ARS", "970", NOW.minusSeconds(3600))));

    private final ExchangeRates rates = new ExchangeRates(c -> Optional.ofNullable(usdRates.get(c)));

    @Test
    void fromThePivotUsesTheDirectRate() {
        ExchangeRate usdToEur = rates.between(USD, EUR);

        assertThat(usdToEur.from()).isEqualTo(USD);
        assertThat(usdToEur.to()).isEqualTo(EUR);
        assertThat(usdToEur.rate()).isEqualByComparingTo("0.92");
    }

    @Test
    void toThePivotUsesTheInverse() {
        ExchangeRate eurToUsd = rates.between(EUR, USD);

        assertThat(eurToUsd.from()).isEqualTo(EUR);
        assertThat(eurToUsd.to()).isEqualTo(USD);
        assertThat(eurToUsd.rate()).isEqualByComparingTo("1.086956521739");
    }

    @Test
    void betweenTwoOtherCurrenciesItCrossesThroughThePivot() {
        ExchangeRate eurToArs = rates.between(EUR, ARS);

        assertThat(eurToArs.from()).isEqualTo(EUR);
        assertThat(eurToArs.to()).isEqualTo(ARS);
        assertThat(eurToArs.rate()).isEqualByComparingTo("1054.347826086830");
        assertThat(eurToArs.publishedAt()).as("as old as its oldest part").isEqualTo(NOW.minusSeconds(3600));
    }

    @Test
    void aCurrencyWithoutRateCannotBeConverted() {
        assertThatThrownBy(() -> rates.between(USD, BRL))
                .isInstanceOf(ExchangeRateNotAvailableException.class)
                .hasMessage("No exchange rate available for USD->BRL");
        assertThatThrownBy(() -> rates.between(BRL, EUR))
                .isInstanceOf(ExchangeRateNotAvailableException.class)
                .hasMessage("No exchange rate available for BRL->EUR");
    }

    @Test
    void theSameCurrencyNeedsNoConversion() {
        assertThatThrownBy(() -> rates.between(EUR, EUR)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void quoteFreezesTheAmountInTheAccountCurrency() {
        // P2P de 100 EUR pagado desde la cuenta en USD
        FxQuote quote = rates.quote(Money.of(new BigDecimal("100"), "EUR"), USD);

        assertThat(quote.requested()).isEqualTo(Money.of(new BigDecimal("100"), "EUR"));
        assertThat(quote.charged()).isEqualTo(Money.of(new BigDecimal("108.70"), "USD"));
        assertThat(quote.ratePublishedAt()).isEqualTo(NOW.minusSeconds(60));
    }

}
