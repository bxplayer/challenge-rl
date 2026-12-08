package com.challenge.payments.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.challenge.payments.domain.exception.DomainException;
import com.challenge.payments.domain.exception.DomainValidationException;
import com.challenge.payments.domain.exception.InvalidStatusTransitionException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class TransactionTest {

    // Fecha del ejemplo de pago con tarjeta del enunciado
    private static final Instant CREATED_AT = Instant.parse("2024-10-15T10:20:00Z");
    private static final Clock CLOCK = Clock.fixed(CREATED_AT, ZoneOffset.UTC);
    private static final Clock LATER = Clock.fixed(CREATED_AT.plusSeconds(5), ZoneOffset.UTC);

    private static Transaction cardPayment() {
        CardDetails details = new CardDetails("43211234", new Merchant("Amazon", "12309"), 5411);
        return Transaction.create("113411", Money.of(new BigDecimal("100"), "USD"), details, CLOCK);
    }

    @Test
    void isCreatedPendingWithNewIdAndClockTime() {
        Transaction tx = cardPayment();

        assertThat(tx.status()).isEqualTo(TransactionStatus.PENDING);
        assertThat(tx.id()).isNotBlank();
        assertThat(tx.type()).isEqualTo(TransactionType.CARD);
        assertThat(tx.userId()).isEqualTo("113411");
        assertThat(tx.createdAt()).isEqualTo(CREATED_AT);
        assertThat(tx.updatedAt()).isEqualTo(CREATED_AT);
        assertThat(tx.version()).isEmpty();
    }

    @Test
    void eachTransactionGetsItsOwnId() {
        assertThat(cardPayment().id()).isNotEqualTo(cardPayment().id());
    }

    @Test
    void followsTheHappyPath() {
        Transaction tx = cardPayment();

        tx.markProcessing(LATER);
        tx.markCompleted(LATER);

        assertThat(tx.status()).isEqualTo(TransactionStatus.COMPLETED);
        assertThat(tx.updatedAt()).isEqualTo(CREATED_AT.plusSeconds(5));
        assertThat(tx.createdAt()).isEqualTo(CREATED_AT);
    }

    @Test
    void followsTheCompensationPath() {
        Transaction tx = cardPayment();

        tx.markProcessing(CLOCK);
        tx.markCompensating(CLOCK);
        tx.markReversed(CLOCK);

        assertThat(tx.status()).isEqualTo(TransactionStatus.REVERSED);
    }

    @Test
    void cannotBeProcessedAgainOnceCompleted() {
        Transaction tx = cardPayment();
        tx.markProcessing(CLOCK);
        tx.markCompleted(CLOCK);

        assertThatThrownBy(() -> tx.markProcessing(CLOCK))
                .isInstanceOf(InvalidStatusTransitionException.class)
                .hasMessageContaining("from COMPLETED to PROCESSING");
        assertThat(tx.status()).isEqualTo(TransactionStatus.COMPLETED);
    }

    @Test
    void cannotCompleteWithoutProcessing() {
        Transaction tx = cardPayment();

        assertThatThrownBy(() -> tx.markCompleted(CLOCK))
                .isInstanceOf(InvalidStatusTransitionException.class);
        assertThat(tx.status()).isEqualTo(TransactionStatus.PENDING);
    }

    @Test
    void p2pExposesTheRecipientAsCounterparty() {
        Transaction tx = Transaction.create("113411", Money.of(new BigDecimal("50"), "USD"),
                new P2PDetails("113412", "Cena en restaurante"), CLOCK);

        assertThat(tx.type()).isEqualTo(TransactionType.P2P);
        assertThat(tx.counterpartyId()).contains("113412");
    }

    @Test
    void nonP2PHasNoCounterparty() {
        Transaction tx = Transaction.create("113411", Money.of(new BigDecimal("250"), "EUR"),
                new BankTransferDetails("BANK123", "DE89370400440532013000"), CLOCK);

        assertThat(tx.type()).isEqualTo(TransactionType.BANK_TRANSFER);
        assertThat(tx.counterpartyId()).isEmpty();
    }

    @Test
    void p2pToYourselfIsRejected() {
        assertThatThrownBy(() -> Transaction.create("113411", Money.of(BigDecimal.TEN, "USD"),
                new P2PDetails("113411", null), CLOCK))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("must be different");
    }

    @Test
    void p2pNoteIsOptional() {
        assertThat(new P2PDetails("113412", null).note()).isNull();
    }

    @Test
    void detailsRejectMissingFields() {
        assertThatThrownBy(() -> new CardDetails(" ", new Merchant("Amazon", "12309"), 5411))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("card_id is required");
        assertThatThrownBy(() -> new CardDetails("43211234", null, 5411))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("merchant is required");
        assertThatThrownBy(() -> new Merchant("Amazon", null))
                .hasMessageContaining("merchant.merchant_id is required");
        assertThatThrownBy(() -> new CardDetails("43211234", new Merchant("Amazon", "12309"), 12345))
                .hasMessageContaining("mcc_code must have 4 digits");
        assertThatThrownBy(() -> new BankTransferDetails("BANK123", ""))
                .hasMessageContaining("recipient_account is required");
        assertThatThrownBy(() -> new P2PDetails(null, "nota"))
                .hasMessageContaining("recipient_id is required");
    }

    @Test
    void allDomainErrorsShareTheSameBase() {
        assertThat(new DomainValidationException("x")).isInstanceOf(DomainException.class);
        assertThat(new InvalidStatusTransitionException("id", TransactionStatus.COMPLETED, TransactionStatus.PENDING))
                .isInstanceOf(DomainException.class);
    }

    @Test
    void restoreKeepsTheStoredStatus() {
        Transaction tx = Transaction.restore("abc123", "113411", Money.of(new BigDecimal("100"), "USD"),
                new CardDetails("43211234", new Merchant("Amazon", "12309"), 5411),
                TransactionStatus.COMPLETED, CREATED_AT, CREATED_AT, 3L);

        assertThat(tx.id()).isEqualTo("abc123");
        assertThat(tx.status()).isEqualTo(TransactionStatus.COMPLETED);
        assertThat(tx.version()).contains(3L);
    }

    // ---------- Cotización congelada (paso 4.4) ----------

    private static final Money HUNDRED_GBP = Money.of(new BigDecimal("100"), "GBP");

    private static FxQuote gbpToUsd(Money requested) {
        return FxQuote.of(requested, ExchangeRate.of("USD", "GBP", "0.79", CREATED_AT).inverse());
    }

    @Test
    void aConvertedPaymentIsChargedTheQuotedAmount() {
        Transaction tx = Transaction.create("113411", HUNDRED_GBP, new P2PDetails("113412", null),
                gbpToUsd(HUNDRED_GBP), CLOCK);

        assertThat(tx.amount()).isEqualTo(HUNDRED_GBP);
        assertThat(tx.chargedAmount()).isEqualTo(Money.of(new BigDecimal("126.58"), "USD"));
        assertThat(tx.fx()).isPresent();
    }

    @Test
    void withoutConversionTheChargedAmountIsThePaymentAmount() {
        Transaction tx = cardPayment();

        assertThat(tx.fx()).isEmpty();
        assertThat(tx.chargedAmount()).isEqualTo(tx.amount());
    }

    @Test
    void aCardPaymentCannotCarryAQuote() {
        CardDetails card = new CardDetails("43211234", new Merchant("Amazon", "12309"), 5411);

        assertThatThrownBy(() -> Transaction.create("113411", HUNDRED_GBP, card, gbpToUsd(HUNDRED_GBP), CLOCK))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("card payment is not converted");
    }

    @Test
    void theQuoteMustConvertThePaymentAmount() {
        FxQuote otherAmount = gbpToUsd(Money.of(new BigDecimal("50"), "GBP"));

        assertThatThrownBy(() -> Transaction.create("113411", HUNDRED_GBP, new P2PDetails("113412", null),
                otherAmount, CLOCK))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("quote must convert the payment amount");
    }
}
