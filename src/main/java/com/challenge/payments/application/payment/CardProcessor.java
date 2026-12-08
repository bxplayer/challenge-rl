package com.challenge.payments.application.payment;

import com.challenge.payments.domain.model.CardDetails;
import com.challenge.payments.domain.model.Transaction;
import com.challenge.payments.domain.model.TransactionType;
import com.challenge.payments.domain.port.CardNetwork;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Pago con tarjeta: autorizar (reservar el monto en la tarjeta) y capturar (cobrarlo).
 * Si la captura falla, se anula la autorización para liberar la reserva.
 */
@Component
class CardProcessor implements PaymentProcessor {

    static final String AUTHORIZE = "authorize";
    static final String VOID = "void";
    static final String CAPTURE = "capture";

    private final CardNetwork cardNetwork;

    CardProcessor(CardNetwork cardNetwork) {
        this.cardNetwork = cardNetwork;
    }

    @Override
    public TransactionType type() {
        return TransactionType.CARD;
    }

    @Override
    public List<SagaStep> steps(Transaction tx) {
        CardDetails card = PaymentProcessor.detailsOf(tx, CardDetails.class);
        return List.of(
                SagaStep.compensable(AUTHORIZE,
                        ctx -> cardNetwork.authorize(ctx.operation(AUTHORIZE), card.cardId(), tx.amount(),
                                card.merchant(), card.mccCode()),
                        VOID,
                        ctx -> cardNetwork.voidAuthorization(ctx.operation(VOID), ctx.referenceOf(AUTHORIZE))),
                SagaStep.of(CAPTURE,
                        ctx -> cardNetwork.capture(ctx.operation(CAPTURE), ctx.referenceOf(AUTHORIZE), tx.amount())));
    }
}
