package com.challenge.payments.application.payment;

import com.challenge.payments.domain.model.BankTransferDetails;
import com.challenge.payments.domain.model.Transaction;
import com.challenge.payments.domain.model.TransactionType;
import com.challenge.payments.domain.port.BankNetwork;
import com.challenge.payments.domain.port.Ledger;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Transferencia bancaria: debitar el saldo del usuario y enviar el dinero por la red bancaria.
 * Si la red rechaza el envío, se devuelve el débito.
 */
@Component
class BankTransferProcessor implements PaymentProcessor {

    static final String DEBIT = "debit";
    static final String REFUND = "refund";
    static final String SEND = "send";

    private final Ledger ledger;
    private final BankNetwork bankNetwork;

    BankTransferProcessor(Ledger ledger, BankNetwork bankNetwork) {
        this.ledger = ledger;
        this.bankNetwork = bankNetwork;
    }

    @Override
    public TransactionType type() {
        return TransactionType.BANK_TRANSFER;
    }

    @Override
    public List<SagaStep> steps(Transaction tx) {
        BankTransferDetails bank = PaymentProcessor.detailsOf(tx, BankTransferDetails.class);
        return List.of(
                SagaStep.compensable(DEBIT,
                        ctx -> ledger.debit(ctx.operation(DEBIT), tx.userId(), tx.chargedAmount()),
                        REFUND,
                        ctx -> ledger.refund(ctx.operation(REFUND), ctx.referenceOf(DEBIT), tx.userId(),
                                tx.chargedAmount())),
                SagaStep.of(SEND,
                        ctx -> bankNetwork.send(ctx.operation(SEND), bank.bankCode(), bank.recipientAccount(),
                                tx.amount())));
    }
}
