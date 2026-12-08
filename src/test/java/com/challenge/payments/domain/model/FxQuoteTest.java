package com.challenge.payments.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.challenge.payments.domain.exception.DomainValidationException;
import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class FxQuoteTest {

    private static final Instant NOW = Instant.parse("2024-10-15T10:20:00Z");

    @Test
    void freezesTheConversionWithItsRateAndDate() {
        // P2P de 50 USD pagado desde una cuenta en EUR
        ExchangeRate usdToEur = ExchangeRate.of("USD", "EUR", "0.9137", NOW.minusSeconds(600));

        FxQuote quote = FxQuote.of(Money.of(new BigDecimal("50"), "USD"), usdToEur);

        assertThat(quote.requested()).isEqualTo(Money.of(new BigDecimal("50"), "USD"));
        // 50 × 0,9137 = 45,685: un 5 exacto, que HALF_EVEN lleva al par más cercano (45,68, no 45,69)
        assertThat(quote.charged()).isEqualTo(Money.of(new BigDecimal("45.68"), "EUR"));
        assertThat(quote.rate()).isEqualByComparingTo("0.9137");
        assertThat(quote.ratePublishedAt()).isEqualTo(NOW.minusSeconds(600));
    }

    @Test
    void aQuoteNeedsTwoDifferentCurrencies() {
        Money fifty = Money.of(new BigDecimal("50"), "USD");

        assertThatThrownBy(() -> new FxQuote(fifty, fifty, BigDecimal.ONE, NOW))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("two different currencies");
    }
}
