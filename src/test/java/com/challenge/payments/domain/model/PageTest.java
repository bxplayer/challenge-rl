package com.challenge.payments.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.challenge.payments.domain.exception.DomainValidationException;
import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;

/** PageRequest y PageResult. */
class PageTest {

    @Test
    void firstPageIsTheNewestTwenty() {
        PageRequest first = PageRequest.firstPage();

        assertThat(first.page()).isZero();
        assertThat(first.size()).isEqualTo(20);
        assertThat(first.sortField()).isEqualTo(SortField.CREATED_AT);
        assertThat(first.direction()).isEqualTo(SortDirection.DESC);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1, 101})
    void rejectsSizesOutOfRange(int size) {
        assertThatThrownBy(() -> new PageRequest(0, size, SortField.CREATED_AT, SortDirection.DESC))
                .isInstanceOf(DomainValidationException.class)
                .hasMessage("size must be between 1 and 100");
    }

    @Test
    void rejectsNegativePages() {
        assertThatThrownBy(() -> new PageRequest(-1, 20, SortField.CREATED_AT, SortDirection.DESC))
                .hasMessage("page must be 0 or greater");
    }

    @Test
    void offsetDoesNotOverflowForHugePages() {
        PageRequest far = new PageRequest(Integer.MAX_VALUE, 100, SortField.AMOUNT, SortDirection.ASC);

        assertThat(far.offset()).isEqualTo(Integer.MAX_VALUE * 100L).isPositive();
    }

    @ParameterizedTest(name = "{0} elementos de a {1} = {2} páginas")
    @CsvSource({"0, 20, 0", "1, 20, 1", "20, 20, 1", "21, 20, 2", "100, 20, 5"})
    void computesTotalPages(long total, int size, long pages) {
        assertThat(new PageResult<>(List.of(), 0, size, total).totalPages()).isEqualTo(pages);
    }

    @Test
    void mapTransformsTheContentAndKeepsThePageData() {
        PageResult<Integer> numbers = new PageResult<>(List.of(1, 2, 3), 2, 3, 9);

        PageResult<String> texts = numbers.map(n -> "#" + n);

        assertThat(texts.content()).containsExactly("#1", "#2", "#3");
        assertThat(texts.page()).isEqualTo(2);
        assertThat(texts.totalElements()).isEqualTo(9);
        assertThat(texts.totalPages()).isEqualTo(3);
    }

    @Test
    void contentIsImmutable() {
        PageResult<Integer> page = new PageResult<>(new java.util.ArrayList<>(List.of(1)), 0, 20, 1);

        assertThatThrownBy(() -> page.content().add(2)).isInstanceOf(UnsupportedOperationException.class);
    }
}
