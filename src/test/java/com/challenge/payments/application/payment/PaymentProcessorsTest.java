package com.challenge.payments.application.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.challenge.payments.application.fx.ExchangeRates;
import com.challenge.payments.domain.model.Account;
import com.challenge.payments.domain.model.BankTransferDetails;
import com.challenge.payments.domain.model.ExchangeRate;
import com.challenge.payments.domain.model.CardDetails;
import com.challenge.payments.domain.model.Merchant;
import com.challenge.payments.domain.model.Money;
import com.challenge.payments.domain.model.OperationReference;
import com.challenge.payments.domain.model.P2PDetails;
import com.challenge.payments.domain.model.Transaction;
import com.challenge.payments.domain.model.TransactionDetails;
import com.challenge.payments.domain.model.TransactionStatus;
import com.challenge.payments.domain.model.TransactionType;
import com.challenge.payments.domain.port.AccountRepository;
import com.challenge.payments.domain.port.BankNetwork;
import com.challenge.payments.domain.port.CardNetwork;
import com.challenge.payments.domain.port.GatewayResult;
import com.challenge.payments.domain.port.Ledger;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Currency;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * Las estrategias: qué pasos declara cada medio de pago y a qué sistema llama cada paso.
 */
class PaymentProcessorsTest {

    private final CardNetwork cardNetwork = mock(CardNetwork.class);
    private final BankNetwork bankNetwork = mock(BankNetwork.class);
    private final Ledger ledger = mock(Ledger.class);
    private final AccountRepository accounts = mock(AccountRepository.class);
    // Solo la tasa USD → ARS, como la tabla fx_rates: 1 USD = 1000 ARS
    private final ExchangeRates rates = new ExchangeRates(c -> c.getCurrencyCode().equals("ARS")
            ? Optional.of(ExchangeRate.of("USD", "ARS", "1000", Instant.parse("2024-10-15T10:00:00Z")))
            : Optional.empty());
    private final P2PProcessor p2pProcessor = new P2PProcessor(ledger, accounts, rates);

    private static final Money USD_100 = Money.of(new BigDecimal("100"), "USD");
    private static final GatewayResult OK = new GatewayResult.Approved("ext-1");

    private static Transaction tx(TransactionDetails details) {
        Instant at = Instant.parse("2024-10-15T10:20:00Z");
        return Transaction.restore("abc123", "113411", USD_100, details, TransactionStatus.PROCESSING, at, at, 1L);
    }

    private static List<String> names(List<SagaStep> steps) {
        return steps.stream().map(SagaStep::name).toList();
    }

    private static String compensationName(SagaStep step) {
        return step.compensationIfAny().map(SagaStep.Compensation::name).orElse(null);
    }

    // ---------- Tarjeta ----------

    @Test
    void cardAuthorizesThenCapturesAndVoidsTheAuthorizationIfNeeded() {
        Transaction card = tx(new CardDetails("43211234", new Merchant("Amazon", "12309"), 5411));
        List<SagaStep> steps = new CardProcessor(cardNetwork).steps(card);

        assertThat(names(steps)).containsExactly("authorize", "capture");
        assertThat(compensationName(steps.get(0))).isEqualTo("void");
        assertThat(steps.get(1).compensationIfAny()).isEmpty();
    }

    @Test
    void cardStepsCallTheCardNetworkWithTheRightReferences() {
        Transaction card = tx(new CardDetails("43211234", new Merchant("Amazon", "12309"), 5411));
        List<SagaStep> steps = new CardProcessor(cardNetwork).steps(card);
        StepContext afterAuthorize = StepContext.of(card, Map.of("authorize", "auth-777"));
        when(cardNetwork.authorize(any(), any(), any(), any(), anyInt())).thenReturn(OK);
        when(cardNetwork.capture(any(), any(), any())).thenReturn(OK);
        when(cardNetwork.voidAuthorization(any(), any())).thenReturn(OK);

        steps.get(0).action().execute(StepContext.of(card, Map.of()));
        steps.get(1).action().execute(afterAuthorize);
        steps.get(0).compensation().action().execute(afterAuthorize);

        verify(cardNetwork).authorize(OperationReference.of("abc123", "authorize"), "43211234", USD_100,
                new Merchant("Amazon", "12309"), 5411);
        // La captura y la anulación usan la autorización del paso anterior
        verify(cardNetwork).capture(OperationReference.of("abc123", "capture"), "auth-777", USD_100);
        verify(cardNetwork).voidAuthorization(OperationReference.of("abc123", "void"), "auth-777");
    }

    // ---------- Transferencia ----------

    @Test
    void bankTransferDebitsThenSendsAndRefundsIfTheBankRejects() {
        Transaction bank = tx(new BankTransferDetails("BANK123", "DE89370400440532013000"));
        List<SagaStep> steps = new BankTransferProcessor(ledger, bankNetwork).steps(bank);
        StepContext afterDebit = StepContext.of(bank, Map.of("debit", "ledger-debit-1"));
        when(ledger.debit(any(), any(), any())).thenReturn(OK);
        when(bankNetwork.send(any(), any(), any(), any())).thenReturn(OK);
        when(ledger.refund(any(), any(), any(), any())).thenReturn(OK);

        steps.get(0).action().execute(StepContext.of(bank, Map.of()));
        steps.get(1).action().execute(afterDebit);
        steps.get(0).compensation().action().execute(afterDebit);

        assertThat(names(steps)).containsExactly("debit", "send");
        assertThat(compensationName(steps.get(0))).isEqualTo("refund");
        verify(ledger).debit(OperationReference.of("abc123", "debit"), "113411", USD_100);
        verify(bankNetwork).send(OperationReference.of("abc123", "send"), "BANK123", "DE89370400440532013000", USD_100);
        verify(ledger).refund(OperationReference.of("abc123", "refund"), "ledger-debit-1", "113411", USD_100);
    }

    // ---------- P2P ----------

    @Test
    void p2pDebitsTheSenderCreditsTheRecipientAndRefundsTheSender() {
        Transaction p2p = tx(new P2PDetails("113412", "Cena en restaurante"));
        recipientHas(account("USD", true), account("ARS", false));
        List<SagaStep> steps = p2pProcessor.steps(p2p);
        StepContext afterDebit = StepContext.of(p2p, Map.of("debit", "ledger-debit-1"));
        when(ledger.debit(any(), any(), any())).thenReturn(OK);
        when(ledger.credit(any(), any(), any())).thenReturn(OK);
        when(ledger.refund(any(), any(), any(), any())).thenReturn(OK);

        steps.get(0).action().execute(StepContext.of(p2p, Map.of()));
        steps.get(1).action().execute(afterDebit);
        steps.get(0).compensation().action().execute(afterDebit);

        assertThat(names(steps)).containsExactly("debit", "credit");
        verify(ledger).debit(OperationReference.of("abc123", "debit"), "113411", USD_100);
        verify(ledger).credit(OperationReference.of("abc123", "credit"), "113412", USD_100);
        verify(ledger).refund(eq(OperationReference.of("abc123", "refund")), eq("ledger-debit-1"), eq("113411"), eq(USD_100));
    }

    @Test
    void aRecipientWithoutAnAccountInThePaymentCurrencyIsCreditedConvertedToItsPrimaryAccount() {
        Transaction p2p = tx(new P2PDetails("113412", null));
        recipientHas(account("ARS", true));
        when(ledger.credit(any(), any(), any())).thenReturn(OK);

        p2pProcessor.steps(p2p).get(1).action().execute(StepContext.of(p2p, Map.of("debit", "ledger-debit-1")));

        // 100 USD a 1000 ARS por dólar
        verify(ledger).credit(OperationReference.of("abc123", "credit"), "113412",
                Money.of(new BigDecimal("100000.00"), "ARS"));
    }

    @Test
    void withoutARateToTheRecipientsAccountTheCreditIsDeclinedAndTheSenderIsRefunded() {
        Transaction p2p = Transaction.restore("abc123", "113411", Money.of(new BigDecimal("100"), "GBP"),
                new P2PDetails("113412", null), TransactionStatus.PROCESSING, Instant.EPOCH, Instant.EPOCH, 1L);
        recipientHas(account("ARS", true));

        GatewayResult result = p2pProcessor.steps(p2p).get(1).action()
                .execute(StepContext.of(p2p, Map.of("debit", "ledger-debit-1")));

        assertThat(result).isEqualTo(new GatewayResult.Declined(P2PProcessor.NO_RATE_FOR_RECIPIENT));
    }

    @Test
    void anUnknownRecipientIsLeftToTheLedgerToDecline() {
        Transaction p2p = tx(new P2PDetails("nobody", null));
        when(accounts.findByUser("nobody")).thenReturn(List.of());
        when(ledger.credit(any(), any(), any())).thenReturn(new GatewayResult.Declined("recipient account not found"));

        p2pProcessor.steps(p2p).get(1).action().execute(StepContext.of(p2p, Map.of("debit", "ledger-debit-1")));

        verify(ledger).credit(OperationReference.of("abc123", "credit"), "nobody", USD_100);
    }

    private void recipientHas(Account... owned) {
        when(accounts.findByUser("113412")).thenReturn(List.of(owned));
    }

    private static Account account(String currency, boolean primary) {
        return new Account("113412", Currency.getInstance(currency), BigDecimal.ZERO, Account.Status.ACTIVE, primary);
    }

    // ---------- Contexto y errores de programación ----------

    @Test
    void askingForAStepThatWasNotApprovedIsABug() {
        Transaction card = tx(new CardDetails("43211234", new Merchant("Amazon", "12309"), 5411));
        SagaStep capture = new CardProcessor(cardNetwork).steps(card).get(1);

        assertThatThrownBy(() -> capture.action().execute(StepContext.of(card, Map.of())))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Step 'authorize' of transaction abc123 has no approved reference");
    }

    @Test
    void theWrongStrategyForATransactionIsABug() {
        Transaction p2p = tx(new P2PDetails("113412", null));

        assertThatThrownBy(() -> new CardProcessor(cardNetwork).steps(p2p))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("has P2PDetails, expected CardDetails");
    }

    // ---------- Registro ----------

    @Test
    void theRegistryFindsTheStrategyForEachType() {
        PaymentProcessors registry = new PaymentProcessors(List.of(new CardProcessor(cardNetwork),
                new BankTransferProcessor(ledger, bankNetwork), p2pProcessor));

        assertThat(registry.forType(TransactionType.CARD)).isInstanceOf(CardProcessor.class);
        assertThat(registry.forType(TransactionType.BANK_TRANSFER)).isInstanceOf(BankTransferProcessor.class);
        assertThat(registry.forType(TransactionType.P2P)).isInstanceOf(P2PProcessor.class);
    }

    @Test
    void aMissingStrategyStopsTheApplication() {
        assertThatThrownBy(() -> new PaymentProcessors(List.of(new CardProcessor(cardNetwork), p2pProcessor)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("No payment processor for BANK_TRANSFER");
    }

    @Test
    void twoStrategiesForTheSameTypeStopTheApplication() {
        assertThatThrownBy(() -> new PaymentProcessors(List.of(p2pProcessor, p2pProcessor,
                new CardProcessor(cardNetwork), new BankTransferProcessor(ledger, bankNetwork))))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Two payment processors for P2P");
    }
}
