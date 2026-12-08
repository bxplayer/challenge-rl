package com.challenge.payments.application.payment;

import com.challenge.payments.application.fx.ExchangeRates;
import com.challenge.payments.domain.exception.ExchangeRateNotAvailableException;
import com.challenge.payments.domain.model.Account;
import com.challenge.payments.domain.model.Money;
import com.challenge.payments.domain.model.P2PDetails;
import com.challenge.payments.domain.model.Transaction;
import com.challenge.payments.domain.model.TransactionType;
import com.challenge.payments.domain.port.AccountRepository;
import com.challenge.payments.domain.port.GatewayResult;
import com.challenge.payments.domain.port.Ledger;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Transferencia P2P: debitar al emisor y acreditar al receptor, las dos cuentas en nuestra plataforma.
 * Si el crédito falla, se devuelve el débito al emisor.
 * <p>
 * Las cuentas son solo en ARS y USD. El receptor cobra en su cuenta de la moneda del pago si la tiene; si no
 * (un pago en EUR, o en USD a alguien que solo tiene pesos), lo cobra convertido a su cuenta principal.
 */
@Component
class P2PProcessor implements PaymentProcessor {

    static final String DEBIT = "debit";
    static final String REFUND = "refund";
    static final String CREDIT = "credit";
    static final String NO_RATE_FOR_RECIPIENT = "no exchange rate to the recipient's account";

    private final Ledger ledger;
    private final AccountRepository accounts;
    private final ExchangeRates exchangeRates;

    P2PProcessor(Ledger ledger, AccountRepository accounts, ExchangeRates exchangeRates) {
        this.ledger = ledger;
        this.accounts = accounts;
        this.exchangeRates = exchangeRates;
    }

    @Override
    public TransactionType type() {
        return TransactionType.P2P;
    }

    @Override
    public List<SagaStep> steps(Transaction tx) {
        P2PDetails p2p = PaymentProcessor.detailsOf(tx, P2PDetails.class);
        return List.of(
                SagaStep.compensable(DEBIT,
                        ctx -> ledger.debit(ctx.operation(DEBIT), tx.userId(), tx.chargedAmount()),
                        REFUND,
                        ctx -> ledger.refund(ctx.operation(REFUND), ctx.referenceOf(DEBIT), tx.userId(),
                                tx.chargedAmount())),
                SagaStep.of(CREDIT, ctx -> {
                    Optional<Money> credited;
                    try {
                        credited = creditFor(p2p.recipientId(), tx.amount());
                    } catch (ExchangeRateNotAvailableException e) {
                        return new GatewayResult.Declined(NO_RATE_FOR_RECIPIENT);
                    }
                    // Sin cuentas no hay a qué convertir: el ledger rechaza al receptor inexistente con su motivo
                    return ledger.credit(ctx.operation(CREDIT), p2p.recipientId(), credited.orElse(tx.amount()));
                }));
    }

    /**
     * Lo que recibe el receptor: el mismo monto si tiene cuenta en esa moneda, o convertido a su cuenta principal.
     * La tasa se toma al acreditar y no se congela: el crédito es el último paso (nunca se devuelve) y el ledger lo
     * anota una sola vez por referencia, así que un reintento no cambia lo acreditado.
     */
    private Optional<Money> creditFor(String recipientId, Money amount) {
        List<Account> owned = accounts.findByUser(recipientId);
        if (owned.stream().anyMatch(account -> account.currency().equals(amount.currency()))) {
            return Optional.of(amount);
        }
        return owned.stream().filter(Account::primary).findFirst()
                .map(primary -> exchangeRates.quote(amount, primary.currency()).charged());
    }
}
