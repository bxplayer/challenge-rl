package com.challenge.payments.domain.model;

public record P2PDetails(String recipientId, String note) implements TransactionDetails {

    public P2PDetails {
        Require.notBlank(recipientId, "recipient_id");
        // note es opcional
    }

    @Override
    public TransactionType type() {
        return TransactionType.P2P;
    }
}
