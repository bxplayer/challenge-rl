package com.challenge.payments.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.challenge.payments.api.dto.BankTransferRequest;
import com.challenge.payments.api.dto.CardPaymentRequest;
import com.challenge.payments.api.dto.CreateTransactionRequest;
import com.challenge.payments.api.dto.P2PTransferRequest;
import com.challenge.payments.api.mapper.TransactionApiMapper;
import com.challenge.payments.application.usecase.CreateTransactionCommand;
import com.challenge.payments.domain.model.BankTransferDetails;
import com.challenge.payments.domain.model.CardDetails;
import com.challenge.payments.domain.model.Merchant;
import com.challenge.payments.domain.model.Money;
import com.challenge.payments.domain.model.P2PDetails;
import com.challenge.payments.domain.model.Transaction;
import com.challenge.payments.domain.model.TransactionDetails;
import com.challenge.payments.domain.model.TransactionStatus;
import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.skyscreamer.jsonassert.JSONAssert;
import org.skyscreamer.jsonassert.JSONCompareMode;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.json.JsonTest;
import tools.jackson.databind.exc.InvalidTypeIdException;
import tools.jackson.databind.exc.UnrecognizedPropertyException;
import tools.jackson.databind.json.JsonMapper;

/**
 * El contrato JSON contra los ejemplos del enunciado, usando el JsonMapper configurado por Spring.
 */
@JsonTest
class TransactionJsonContractTest {

    @Autowired
    private JsonMapper json;

    private final TransactionApiMapper mapper = new TransactionApiMapper();

    // ---------- Requests ----------

    @Test
    void readsTheCardPaymentRequest() {
        CreateTransactionRequest request = read("""
                {
                  "type": "CARD",
                  "card_id": "43211234",
                  "user_id": "113411",
                  "amount": 100,
                  "currency": "USD",
                  "merchant": { "name": "Amazon", "merchant_id": "12309" },
                  "mcc_code": 5411
                }""");

        assertThat(request).isInstanceOf(CardPaymentRequest.class);
        CardPaymentRequest card = (CardPaymentRequest) request;
        assertThat(card.cardId()).isEqualTo("43211234");
        assertThat(card.merchant().merchantId()).isEqualTo("12309");
        assertThat(card.mccCode()).isEqualTo(5411);
    }

    @Test
    void readsTheBankTransferRequest() {
        CreateTransactionRequest request = read("""
                {
                  "type": "BANK_TRANSFER",
                  "user_id": "113411",
                  "amount": 250,
                  "currency": "EUR",
                  "bank_code": "BANK123",
                  "recipient_account": "DE89370400440532013000"
                }""");

        assertThat(request).isInstanceOf(BankTransferRequest.class);
        assertThat(((BankTransferRequest) request).recipientAccount()).isEqualTo("DE89370400440532013000");
    }

    @Test
    void readsTheP2PRequest() {
        CreateTransactionRequest request = read("""
                {
                  "type": "P2P",
                  "sender_id": "113411",
                  "recipient_id": "113412",
                  "amount": 50,
                  "currency": "USD",
                  "note": "Cena en restaurante"
                }""");

        assertThat(request).isInstanceOf(P2PTransferRequest.class);
        assertThat(((P2PTransferRequest) request).senderId()).isEqualTo("113411");
    }

    @Test
    void rejectsAnUnknownType() {
        assertThatThrownBy(() -> read("""
                { "type": "CRYPTO", "amount": 10, "currency": "USD" }"""))
                .isInstanceOf(InvalidTypeIdException.class);
    }

    @Test
    void rejectsAMissingType() {
        assertThatThrownBy(() -> read("""
                { "user_id": "113411", "amount": 10, "currency": "USD" }"""))
                .isInstanceOf(InvalidTypeIdException.class);
    }

    @Test
    void rejectsUnknownFieldsInsteadOfIgnoringThem() {
        assertThatThrownBy(() -> read("""
                { "type": "P2P", "sender_id": "113411", "recipient_id": "113412",
                  "ammount": 50, "currency": "USD" }"""))
                .isInstanceOf(UnrecognizedPropertyException.class)
                .hasMessageContaining("ammount");
    }

    @Test
    void rejectsServerGeneratedFieldsInTheRequest() {
        assertThatThrownBy(() -> read("""
                { "type": "P2P", "transfer_id": "ghi789", "sender_id": "113411",
                  "recipient_id": "113412", "amount": 50, "currency": "USD" }"""))
                .isInstanceOf(UnrecognizedPropertyException.class);
    }

    // ---------- Responses: idénticas a los ejemplos del enunciado (más "type") ----------

    @Test
    void writesTheCardPaymentExactlyLikeTheStatement() throws Exception {
        Transaction tx = stored("abc123", "113411", "100", "USD", TransactionStatus.COMPLETED,
                "2024-10-15T10:20:00Z", new CardDetails("43211234", new Merchant("Amazon", "12309"), 5411));

        assertJson(tx, """
                {
                  "type": "CARD",
                  "payment_id": "abc123",
                  "card_id": "43211234",
                  "user_id": "113411",
                  "amount": 100,
                  "currency": "USD",
                  "status": "COMPLETED",
                  "created_at": "2024-10-15T10:20:00Z",
                  "merchant": { "name": "Amazon", "merchant_id": "12309" },
                  "mcc_code": 5411
                }""");
    }

    @Test
    void writesTheBankTransferExactlyLikeTheStatement() throws Exception {
        Transaction tx = stored("def456", "113411", "250", "EUR", TransactionStatus.PENDING,
                "2024-10-14T08:45:30Z", new BankTransferDetails("BANK123", "DE89370400440532013000"));

        assertJson(tx, """
                {
                  "type": "BANK_TRANSFER",
                  "transaction_id": "def456",
                  "user_id": "113411",
                  "amount": 250,
                  "currency": "EUR",
                  "status": "PENDING",
                  "created_at": "2024-10-14T08:45:30Z",
                  "bank_code": "BANK123",
                  "recipient_account": "DE89370400440532013000"
                }""");
    }

    @Test
    void writesTheP2PExactlyLikeTheStatement() throws Exception {
        Transaction tx = stored("ghi789", "113411", "50", "USD", TransactionStatus.COMPLETED,
                "2024-10-14T15:30:45Z", new P2PDetails("113412", "Cena en restaurante"));

        assertJson(tx, """
                {
                  "type": "P2P",
                  "transfer_id": "ghi789",
                  "sender_id": "113411",
                  "recipient_id": "113412",
                  "amount": 50,
                  "currency": "USD",
                  "status": "COMPLETED",
                  "created_at": "2024-10-14T15:30:45Z",
                  "note": "Cena en restaurante"
                }""");
    }

    @Test
    void writesAmountsWithoutExtraZerosAndDatesWithSeconds() {
        Transaction tx = stored("x1", "113411", "10.50", "USD", TransactionStatus.PENDING,
                "2024-10-14T15:30:45.123456Z", new P2PDetails("113412", null));

        String written = json.writeValueAsString(mapper.toResponse(tx));

        assertThat(written).contains("\"amount\":10.5,").contains("\"created_at\":\"2024-10-14T15:30:45Z\"");
    }

    @Test
    void responseFieldsKeepTheStatementOrder() {
        Transaction tx = stored("abc123", "113411", "100", "USD", TransactionStatus.COMPLETED,
                "2024-10-15T10:20:00Z", new CardDetails("43211234", new Merchant("Amazon", "12309"), 5411));

        assertThat(json.writeValueAsString(mapper.toResponse(tx)))
                .startsWith("{\"type\":\"CARD\",\"payment_id\":\"abc123\",\"card_id\":\"43211234\"");
    }

    // ---------- Request → comando ----------

    @Test
    void p2pOwnerIsTheSender() {
        CreateTransactionCommand command = mapper.toCommand(read("""
                { "type": "P2P", "sender_id": "113411", "recipient_id": "113412",
                  "amount": 50, "currency": "USD", "note": "Cena en restaurante" }"""));

        assertThat(command.userId()).isEqualTo("113411");
        assertThat(command.amount()).isEqualTo(Money.of(new BigDecimal("50"), "USD"));
        assertThat(command.details()).isEqualTo(new P2PDetails("113412", "Cena en restaurante"));
    }

    @Test
    void cardRequestBecomesCardDetails() {
        CreateTransactionCommand command = mapper.toCommand(read("""
                { "type": "CARD", "card_id": "43211234", "user_id": "113411", "amount": 100, "currency": "USD",
                  "merchant": { "name": "Amazon", "merchant_id": "12309" }, "mcc_code": 5411 }"""));

        assertThat(command.details()).isEqualTo(new CardDetails("43211234", new Merchant("Amazon", "12309"), 5411));
    }

    private CreateTransactionRequest read(String body) {
        return json.readValue(body, CreateTransactionRequest.class);
    }

    private void assertJson(Transaction tx, String expected) throws Exception {
        JSONAssert.assertEquals(expected, json.writeValueAsString(mapper.toResponse(tx)), JSONCompareMode.STRICT);
    }

    private static Transaction stored(String id, String userId, String amount, String currency,
                                      TransactionStatus status, String createdAt, TransactionDetails details) {
        Instant at = Instant.parse(createdAt);
        return Transaction.restore(id, userId, Money.of(new BigDecimal(amount), currency), details,
                status, at, at, 0L);
    }
}
