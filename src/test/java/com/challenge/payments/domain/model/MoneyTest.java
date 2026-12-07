package com.challenge.payments.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.challenge.payments.domain.exception.DomainValidationException;
import java.math.BigDecimal;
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
}
