package com.challenge.payments.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.challenge.payments.domain.exception.DomainValidationException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class ExchangeRateTest {

    private static final Instant NOW = Instant.parse("2024-10-15T10:20:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final Duration ONE_DAY = Duration.ofHours(24);

    @Test
    void theInverseGoesTheOtherWay() {
        ExchangeRate usdToEur = ExchangeRate.of("USD", "EUR", "0.92", NOW);

        ExchangeRate eurToUsd = usdToEur.inverse();

        assertThat(eurToUsd.from().getCurrencyCode()).isEqualTo("EUR");
        assertThat(eurToUsd.to().getCurrencyCode()).isEqualTo("USD");
        assertThat(eurToUsd.rate()).isEqualByComparingTo("1.086956521739");
        assertThat(eurToUsd.publishedAt()).isEqualTo(NOW);
    }

    @Test
    void goingAndComingBackKeepsTheAmountAfterRounding() {
        ExchangeRate usdToEur = ExchangeRate.of("USD", "EUR", "0.92", NOW);
        Money hundred = Money.of(new BigDecimal("100"), "USD");

        Money back = hundred.convert(usdToEur).convert(usdToEur.inverse());

        assertThat(back).isEqualTo(hundred);
    }

    @Test
    void aCrossRateGoesThroughThePivotCurrencyAndIsAsOldAsItsOldestPart() {
        ExchangeRate eurToUsd = ExchangeRate.of("USD", "EUR", "0.92", NOW).inverse();
        ExchangeRate usdToArs = ExchangeRate.of("USD", "ARS", "970", NOW.minusSeconds(3600));

        ExchangeRate eurToArs = eurToUsd.then(usdToArs);

        assertThat(eurToArs.from().getCurrencyCode()).isEqualTo("EUR");
        assertThat(eurToArs.to().getCurrencyCode()).isEqualTo("ARS");
        assertThat(eurToArs.rate()).isEqualByComparingTo("1054.347826086830");
        assertThat(eurToArs.publishedAt()).isEqualTo(NOW.minusSeconds(3600));
        assertThat(Money.of(new BigDecimal("100"), "EUR").convert(eurToArs).amount())
                .isEqualByComparingTo("105434.78");
    }

    @Test
    void ratesThatDoNotShareTheMiddleCurrencyCannotBeChained() {
        ExchangeRate usdToEur = ExchangeRate.of("USD", "EUR", "0.92", NOW);
        ExchangeRate usdToArs = ExchangeRate.of("USD", "ARS", "970", NOW);

        assertThatThrownBy(() -> usdToEur.then(usdToArs))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("cannot chain USD->EUR with USD->ARS");
    }

    @Test
    void invalidRatesAreRejected() {
        assertThatThrownBy(() -> ExchangeRate.of("USD", "USD", "1", NOW))
                .isInstanceOf(DomainValidationException.class).hasMessageContaining("two different currencies");
        assertThatThrownBy(() -> ExchangeRate.of("USD", "EUR", "0", NOW))
                .isInstanceOf(DomainValidationException.class).hasMessageContaining("greater than zero");
        assertThatThrownBy(() -> ExchangeRate.of("USD", "EUR", "-0.92", NOW))
                .isInstanceOf(DomainValidationException.class).hasMessageContaining("greater than zero");
        assertThatThrownBy(() -> ExchangeRate.of("USD", "XYZ", "0.92", NOW))
                .isInstanceOf(DomainValidationException.class).hasMessageContaining("invalid ISO 4217 currency");
        assertThatThrownBy(() -> ExchangeRate.of("USD", "EUR", "0.92", null))
                .isInstanceOf(DomainValidationException.class).hasMessageContaining("published_at is required");
    }
}
