package com.challenge.payments.domain.model;

public record CardDetails(String cardId, Merchant merchant, int mccCode) implements TransactionDetails {

    public CardDetails {
        Require.notBlank(cardId, "card_id");
        Require.notNull(merchant, "merchant");
        // MCC (Merchant Category Code, ISO 18245): 4 dígitos
        Require.isTrue(mccCode >= 0 && mccCode <= 9999, "mcc_code must have 4 digits");
    }

    @Override
    public TransactionType type() {
        return TransactionType.CARD;
    }
}
