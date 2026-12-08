package com.challenge.payments.application.usecase;

import static org.assertj.core.api.Assertions.assertThat;

import com.challenge.payments.domain.model.CardDetails;
import com.challenge.payments.domain.model.Merchant;
import com.challenge.payments.domain.model.Money;
import com.challenge.payments.domain.model.P2PDetails;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class RequestFingerprintTest {

    private static CreateTransactionCommand card(String amount) {
        return new CreateTransactionCommand("113411", Money.of(new BigDecimal(amount), "USD"),
                new CardDetails("43211234", new Merchant("Amazon", "12309"), 5411));
    }

    @Test
    void isA64CharHexSha256() {
        assertThat(RequestFingerprint.of(card("100"))).hasSize(64).matches("[0-9a-f]{64}");
    }

    @Test
    void sameRequestGivesSameFingerprint() {
        assertThat(RequestFingerprint.of(card("100"))).isEqualTo(RequestFingerprint.of(card("100")));
    }

    @Test
    void amountScaleDoesNotChangeTheFingerprint() {
        assertThat(RequestFingerprint.of(card("100"))).isEqualTo(RequestFingerprint.of(card("100.00")));
    }

    @Test
    void anyDifferenceChangesTheFingerprint() {
        String base = RequestFingerprint.of(card("100"));

        assertThat(RequestFingerprint.of(card("100.01"))).isNotEqualTo(base);
        assertThat(RequestFingerprint.of(new CreateTransactionCommand("113411",
                Money.of(new BigDecimal("100"), "USD"),
                new CardDetails("43211234", new Merchant("Amazon", "99999"), 5411)))).isNotEqualTo(base);
        assertThat(RequestFingerprint.of(new CreateTransactionCommand("113411",
                Money.of(new BigDecimal("100"), "EUR"),
                new CardDetails("43211234", new Merchant("Amazon", "12309"), 5411)))).isNotEqualTo(base);
    }

    @Test
    void separatorAvoidsAmbiguousConcatenations() {
        // "ab"+"c" y "a"+"bc" no deben producir la misma huella
        CreateTransactionCommand a = new CreateTransactionCommand("113411", Money.of(BigDecimal.TEN, "USD"),
                new P2PDetails("ab", "c"));
        CreateTransactionCommand b = new CreateTransactionCommand("113411", Money.of(BigDecimal.TEN, "USD"),
                new P2PDetails("a", "bc"));

        assertThat(RequestFingerprint.of(a)).isNotEqualTo(RequestFingerprint.of(b));
    }
}
