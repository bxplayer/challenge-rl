package com.challenge.payments.domain.model;

import static com.challenge.payments.domain.model.TransactionStatus.COMPENSATING;
import static com.challenge.payments.domain.model.TransactionStatus.COMPENSATION_FAILED;
import static com.challenge.payments.domain.model.TransactionStatus.COMPLETED;
import static com.challenge.payments.domain.model.TransactionStatus.FAILED;
import static com.challenge.payments.domain.model.TransactionStatus.PENDING;
import static com.challenge.payments.domain.model.TransactionStatus.PROCESSING;
import static com.challenge.payments.domain.model.TransactionStatus.REVERSED;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

class TransactionStatusTest {

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource({
            "PENDING, PROCESSING",
            "PROCESSING, COMPLETED",
            "PROCESSING, FAILED",
            "PROCESSING, COMPENSATING",
            "COMPENSATING, REVERSED",
            "COMPENSATING, COMPENSATION_FAILED"
    })
    void allowsValidTransitions(TransactionStatus from, TransactionStatus to) {
        assertThat(from.canTransitionTo(to)).isTrue();
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource({
            "PENDING, COMPLETED",
            "PENDING, COMPENSATING",
            "PROCESSING, PENDING",
            "PROCESSING, REVERSED",
            "COMPLETED, PROCESSING",
            "COMPLETED, COMPENSATING",
            "FAILED, PROCESSING",
            "REVERSED, PROCESSING",
            "COMPENSATING, COMPLETED"
    })
    void rejectsInvalidTransitions(TransactionStatus from, TransactionStatus to) {
        assertThat(from.canTransitionTo(to)).isFalse();
    }

    @ParameterizedTest
    @EnumSource(TransactionStatus.class)
    void noStatusCanTransitionToItself(TransactionStatus status) {
        assertThat(status.canTransitionTo(status)).isFalse();
    }

    @Test
    void finalStatesAreTheOnesWithoutNextStatus() {
        assertThat(COMPLETED.isFinal()).isTrue();
        assertThat(FAILED.isFinal()).isTrue();
        assertThat(REVERSED.isFinal()).isTrue();
        assertThat(COMPENSATION_FAILED.isFinal()).isTrue();

        assertThat(PENDING.isFinal()).isFalse();
        assertThat(PROCESSING.isFinal()).isFalse();
        assertThat(COMPENSATING.isFinal()).isFalse();
    }
}
