package com.challenge.payments.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.challenge.payments.domain.exception.DomainValidationException;
import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class MoneyTest {

    @Test
    void normalizesScaleToCurrencyDecimals() {
        Money money = Money.of(new BigDecimal("100"), "USD");

        assertThat(money.amount()).isEqualTo(new BigDecimal("100.00"));
        assertThat(money.currency().getCurrencyCode()).isEqualTo("USD");
    }

    @Test
    void sameAmountWithDifferentScaleIsEqual() {
        assertThat(Money.of(new BigDecimal("50"), "USD")).isEqualTo(Money.of(new BigDecimal("50.00"), "USD"));
    }

    @Test
    void acceptsTrailingZerosBeyondCurrencyDecimals() {
        assertThat(Money.of(new BigDecimal("10.500"), "EUR").amount()).isEqualTo(new BigDecimal("10.50"));
    }

    @Test
    void currencyWithoutDecimalsRejectsFractions() {
        assertThat(Money.of(new BigDecimal("1500"), "JPY").amount()).isEqualTo(new BigDecimal("1500"));
        assertThatThrownBy(() -> Money.of(new BigDecimal("1500.5"), "JPY"))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("JPY allows at most 0 decimals");
    }

    @Test
    void rejectsMoreDecimalsThanTheCurrencyAllows() {
        assertThatThrownBy(() -> Money.of(new BigDecimal("100.999"), "USD"))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("USD allows at most 2 decimals");
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "-0.01"})
    void rejectsZeroOrNegativeAmounts(String amount) {
        assertThatThrownBy(() -> Money.of(new BigDecimal(amount), "USD"))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("greater than zero");
    }

    @ParameterizedTest
    @ValueSource(strings = {"US", "DOLLAR", "usd", "ZZZ"})
    void rejectsInvalidCurrencyCodes(String code) {
        assertThatThrownBy(() -> Money.of(BigDecimal.TEN, code))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("invalid ISO 4217 currency");
    }

    @Test
    void rejectsIsoCodesThatAreNotMoney() {
        assertThatThrownBy(() -> Money.of(BigDecimal.ONE, "XAU"))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("unsupported currency");
    }

    @Test
    void rejectsMissingValues() {
        assertThatThrownBy(() -> Money.of(null, "USD"))
                .isInstanceOf(DomainValidationException.class).hasMessage("amount is required");
        assertThatThrownBy(() -> Money.of(BigDecimal.TEN, null))
                .isInstanceOf(DomainValidationException.class).hasMessage("currency is required");
    }

    // ---------- Conversión (paso 4.1) ----------

    private static final Instant AT = Instant.parse("2024-10-15T10:20:00Z");

    @Test
    void convertsWithTheTargetCurrencyDecimals() {
        Money converted = Money.of(new BigDecimal("100"), "USD").convert(ExchangeRate.of("USD", "EUR", "0.9137", AT));

        assertThat(converted).isEqualTo(Money.of(new BigDecimal("91.37"), "EUR"));
    }

    @Test
    void aCurrencyWithoutDecimalsIsRoundedToWholeUnits() {
        Money converted = Money.of(new BigDecimal("100"), "USD").convert(ExchangeRate.of("USD", "JPY", "151.237", AT));

        assertThat(converted.amount()).isEqualByComparingTo("15124");
        assertThat(converted.amount().scale()).isZero();
    }

    @Test
    void anExactHalfGoesToTheNearestEvenDigit() {
        Money ten = Money.of(new BigDecimal("10"), "USD");

        // 1,225 → 1,22 (2 es par) y 1,235 → 1,24 (4 es par): en promedio no sesga hacia arriba ni hacia abajo
        assertThat(ten.convert(ExchangeRate.of("USD", "EUR", "0.1225", AT)).amount()).isEqualByComparingTo("1.22");
        assertThat(ten.convert(ExchangeRate.of("USD", "EUR", "0.1235", AT)).amount()).isEqualByComparingTo("1.24");
    }

    @Test
    void aRateFromAnotherCurrencyIsRejected() {
        Money euros = Money.of(new BigDecimal("100"), "EUR");

        assertThatThrownBy(() -> euros.convert(ExchangeRate.of("USD", "ARS", "970", AT)))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("cannot convert EUR with a USD->ARS rate");
    }

    @Test
    void anAmountThatRoundsToZeroCannotBeConverted() {
        Money oneCent = Money.of(new BigDecimal("0.01"), "USD");

        assertThatThrownBy(() -> oneCent.convert(ExchangeRate.of("USD", "EUR", "0.001", AT)))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("too small to convert to EUR");
    }
}
