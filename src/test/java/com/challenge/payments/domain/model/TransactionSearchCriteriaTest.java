package com.challenge.payments.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.challenge.payments.domain.exception.DomainValidationException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Currency;
import java.util.Set;
import org.junit.jupiter.api.Test;

class TransactionSearchCriteriaTest {

    private static TransactionSearchCriteria criteria(Instant from, Instant to, String min, String max, String text) {
        return new TransactionSearchCriteria("113411", null, null, null, from, to,
                min == null ? null : new BigDecimal(min), max == null ? null : new BigDecimal(max), text);
    }

    @Test
    void onlyTheUserIsRequired() {
        TransactionSearchCriteria criteria = TransactionSearchCriteria.forUser("113411");

        assertThat(criteria.types()).isEmpty();
        assertThat(criteria.statuses()).isEmpty();
        assertThat(criteria.currencies()).isEmpty();
        assertThat(criteria.searchText()).isEmpty();
    }

    @Test
    void rejectsAMissingUser() {
        assertThatThrownBy(() -> TransactionSearchCriteria.forUser(" "))
                .isInstanceOf(DomainValidationException.class)
                .hasMessage("user_id is required");
    }

    @Test
    void acceptsSeveralValuesPerFilter() {
        TransactionSearchCriteria criteria = new TransactionSearchCriteria("113411",
                Set.of(TransactionType.CARD, TransactionType.P2P), Set.of(TransactionStatus.COMPLETED),
                TransactionSearchCriteria.currencies(Set.of("USD", "EUR")), null, null, null, null, null);

        assertThat(criteria.types()).containsExactlyInAnyOrder(TransactionType.CARD, TransactionType.P2P);
        assertThat(criteria.currencies()).containsExactlyInAnyOrder(Currency.getInstance("USD"),
                Currency.getInstance("EUR"));
    }

    @Test
    void rejectsUnknownCurrencies() {
        assertThatThrownBy(() -> TransactionSearchCriteria.currencies(Set.of("USD", "ZZZ")))
                .isInstanceOf(DomainValidationException.class)
                .hasMessage("invalid ISO 4217 currency: ZZZ");
    }

    @Test
    void acceptsAValidDateRangeIncludingTheSameInstant() {
        Instant day = Instant.parse("2024-10-14T00:00:00Z");

        assertThat(criteria(day, day.plusSeconds(86_400), null, null, null).from()).isEqualTo(day);
        assertThat(criteria(day, day, null, null, null).to()).isEqualTo(day);
    }

    @Test
    void rejectsAnImpossibleDateRange() {
        assertThatThrownBy(() -> criteria(Instant.parse("2024-10-31T00:00:00Z"),
                Instant.parse("2024-10-01T00:00:00Z"), null, null, null))
                .isInstanceOf(DomainValidationException.class)
                .hasMessage("from must not be after to");
    }

    @Test
    void validatesAmountRanges() {
        assertThat(criteria(null, null, "10", "500", null).minAmount()).isEqualByComparingTo("10");
        assertThatThrownBy(() -> criteria(null, null, "500", "10", null))
                .hasMessage("min_amount must not be greater than max_amount");
        assertThatThrownBy(() -> criteria(null, null, "-1", null, null))
                .hasMessage("min_amount must be 0 or greater");
        assertThatThrownBy(() -> criteria(null, null, null, "-1", null))
                .hasMessage("max_amount must be 0 or greater");
    }

    @Test
    void blankTextMeansNoSearchAndTextIsTrimmed() {
        assertThat(criteria(null, null, null, null, "   ").searchText()).isEmpty();
        assertThat(criteria(null, null, null, null, "  restaurante ").searchText()).contains("restaurante");
    }

    @Test
    void rejectsTooLongSearchText() {
        assertThatThrownBy(() -> criteria(null, null, null, null, "x".repeat(101)))
                .hasMessage("q must have at most 100 characters");
    }

    @Test
    void filterSetsAreImmutable() {
        TransactionSearchCriteria criteria = new TransactionSearchCriteria("113411",
                new java.util.HashSet<>(Set.of(TransactionType.CARD)), null, null, null, null, null, null, null);

        assertThatThrownBy(() -> criteria.types().add(TransactionType.P2P))
                .isInstanceOf(UnsupportedOperationException.class);
    }
}
