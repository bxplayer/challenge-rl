package com.challenge.payments.domain.model;

import java.util.Set;

public enum TransactionStatus {
    PENDING,
    PROCESSING,
    COMPLETED,
    FAILED,
    COMPENSATING,
    REVERSED,
    COMPENSATION_FAILED;

    public Set<TransactionStatus> allowedNext() {
        return switch (this) {
            case PENDING -> Set.of(PROCESSING);
            case PROCESSING -> Set.of(COMPLETED, FAILED, COMPENSATING);
            case COMPENSATING -> Set.of(REVERSED, COMPENSATION_FAILED);
            case COMPLETED, FAILED, REVERSED, COMPENSATION_FAILED -> Set.of();
        };
    }

    public boolean canTransitionTo(TransactionStatus next) {
        return allowedNext().contains(next);
    }

    public boolean isFinal() {
        return allowedNext().isEmpty();
    }
}
