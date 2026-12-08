package com.challenge.payments.domain.model;

public record BankTransferDetails(String bankCode, String recipientAccount) implements TransactionDetails {

    public BankTransferDetails {
        Require.notBlank(bankCode, "bank_code");
        Require.notBlank(recipientAccount, "recipient_account");
    }

    @Override
    public TransactionType type() {
        return TransactionType.BANK_TRANSFER;
    }
}
