package com.challenge.payments.domain.event;

import static org.assertj.core.api.Assertions.assertThat;

import com.challenge.payments.domain.model.CardDetails;
import com.challenge.payments.domain.model.Merchant;
import com.challenge.payments.domain.model.Money;
import com.challenge.payments.domain.model.P2PDetails;
import com.challenge.payments.domain.model.Transaction;
import com.challenge.payments.domain.model.TransactionStatus;
import com.challenge.payments.domain.model.TransactionType;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class TransactionStatusChangedTest {

    private static final Clock CREATED = Clock.fixed(Instant.parse("2024-10-14T15:30:45Z"), ZoneOffset.UTC);
    private static final Clock LATER = Clock.fixed(Instant.parse("2024-10-14T15:30:47Z"), ZoneOffset.UTC);

    @Test
    void capturesTheTransitionAndWhenItHappened() {
        Transaction tx = Transaction.create("113411", Money.of(new BigDecimal("100"), "USD"),
                new CardDetails("43211234", new Merchant("Amazon", "12309"), 5411), CREATED);
        tx.markProcessing(LATER);

        TransactionStatusChanged event = TransactionStatusChanged.of(tx, TransactionStatus.PENDING);

        assertThat(event.transactionId()).isEqualTo(tx.id());
        assertThat(event.aggregateId()).isEqualTo(tx.id());
        assertThat(event.type()).isEqualTo(TransactionType.CARD);
        assertThat(event.previousStatus()).isEqualTo(TransactionStatus.PENDING);
        assertThat(event.newStatus()).isEqualTo(TransactionStatus.PROCESSING);
        assertThat(event.occurredAt()).isEqualTo(Instant.parse("2024-10-14T15:30:47Z"));
        assertThat(event.eventType()).isEqualTo("TransactionStatusChanged");
        assertThat(event.counterpartyId()).isNull();
    }

    @Test
    void aP2pEventCarriesBothUsersSoBothCanBeNotified() {
        Transaction tx = Transaction.create("113411", Money.of(new BigDecimal("50"), "USD"),
                new P2PDetails("113412", "Cena en restaurante"), CREATED);
        tx.markProcessing(LATER);

        TransactionStatusChanged event = TransactionStatusChanged.of(tx, TransactionStatus.PENDING);

        assertThat(event.userId()).isEqualTo("113411");
        assertThat(event.counterpartyId()).isEqualTo("113412");
    }

    @Test
    void eachEventHasItsOwnId() {
        Transaction tx = Transaction.create("113411", Money.of(BigDecimal.TEN, "USD"),
                new P2PDetails("113412", null), CREATED);

        assertThat(TransactionStatusChanged.of(tx, TransactionStatus.PENDING).eventId())
                .isNotEqualTo(TransactionStatusChanged.of(tx, TransactionStatus.PENDING).eventId());
    }
}
