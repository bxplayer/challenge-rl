package com.challenge.payments.api.controller;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.challenge.payments.api.mapper.TransactionApiMapper;
import com.challenge.payments.application.usecase.CreateTransactionCommand;
import com.challenge.payments.application.usecase.CreateTransactionResult;
import com.challenge.payments.application.usecase.CreateTransactionUseCase;
import com.challenge.payments.application.usecase.GetTransactionUseCase;
import com.challenge.payments.domain.exception.DomainValidationException;
import com.challenge.payments.domain.exception.IdempotencyKeyConflictException;
import com.challenge.payments.domain.exception.TransactionNotFoundException;
import com.challenge.payments.domain.model.CardDetails;
import com.challenge.payments.domain.model.Merchant;
import com.challenge.payments.domain.model.Money;
import com.challenge.payments.domain.model.Transaction;
import com.challenge.payments.domain.model.TransactionStatus;
import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Capa web aislada: controller, JSON y manejo de errores, con los casos de uso simulados.
 */
@WebMvcTest(TransactionController.class)
@Import(TransactionApiMapper.class)
class TransactionControllerTest {

    private static final String CARD_JSON = """
            {
              "type": "CARD",
              "card_id": "43211234",
              "user_id": "113411",
              "amount": 100,
              "currency": "USD",
              "merchant": { "name": "Amazon", "merchant_id": "12309" },
              "mcc_code": 5411
            }""";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private CreateTransactionUseCase createTransaction;

    @MockitoBean
    private GetTransactionUseCase getTransaction;

    private static Transaction abc123(TransactionStatus status) {
        Instant at = Instant.parse("2024-10-15T10:20:00Z");
        return Transaction.restore("abc123", "113411", Money.of(new BigDecimal("100"), "USD"),
                new CardDetails("43211234", new Merchant("Amazon", "12309"), 5411), status, at, at, 0L);
    }

    private ResultActions postJson(String body, String key) throws Exception {
        var request = post("/api/v1/transactions").contentType(MediaType.APPLICATION_JSON).content(body);
        if (key != null) {
            request.header("Idempotency-Key", key);
        }
        return mvc.perform(request);
    }

    // ---------- Camino feliz ----------

    @Test
    void createReturns202WithLocationAndTheStatementFormat() throws Exception {
        when(createTransaction.execute(any(), eq("k-1")))
                .thenReturn(new CreateTransactionResult(abc123(TransactionStatus.PENDING), false));

        postJson(CARD_JSON, "k-1")
                .andExpect(status().isAccepted())
                .andExpect(header().string("Location", endsWith("/api/v1/transactions/abc123")))
                .andExpect(header().doesNotExist("Idempotent-Replayed"))
                .andExpect(jsonPath("$.type").value("CARD"))
                .andExpect(jsonPath("$.payment_id").value("abc123"))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.amount").value(100))
                .andExpect(jsonPath("$.created_at").value("2024-10-15T10:20:00Z"));
    }

    @Test
    void theRequestIsTranslatedToACommandForTheUseCase() throws Exception {
        when(createTransaction.execute(any(), any()))
                .thenReturn(new CreateTransactionResult(abc123(TransactionStatus.PENDING), false));

        postJson(CARD_JSON, "k-1");

        verify(createTransaction).execute(eq(new CreateTransactionCommand("113411",
                Money.of(new BigDecimal("100"), "USD"),
                new CardDetails("43211234", new Merchant("Amazon", "12309"), 5411))), eq("k-1"));
    }

    @Test
    void aReplayIsMarkedWithAHeader() throws Exception {
        when(createTransaction.execute(any(), eq("k-1")))
                .thenReturn(new CreateTransactionResult(abc123(TransactionStatus.PENDING), true));

        postJson(CARD_JSON, "k-1")
                .andExpect(status().isAccepted())
                .andExpect(header().string("Idempotent-Replayed", "true"));
    }

    @Test
    void getReturnsTheTransaction() throws Exception {
        when(getTransaction.execute("abc123")).thenReturn(abc123(TransactionStatus.COMPLETED));

        mvc.perform(get("/api/v1/transactions/abc123"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payment_id").value("abc123"))
                .andExpect(jsonPath("$.status").value("COMPLETED"));
    }

    // ---------- 400 ----------

    @Test
    void missingIdempotencyKeyIs400() throws Exception {
        postJson(CARD_JSON, null)
                .andExpect(status().isBadRequest())
                .andExpect(header().string("Content-Type", "application/problem+json"))
                .andExpect(jsonPath("$.detail", containsString("Idempotency-Key")));
        verify(createTransaction, never()).execute(any(), any());
    }

    @Test
    void tooLongIdempotencyKeyIs400() throws Exception {
        postJson(CARD_JSON, "x".repeat(256))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail", containsString("between 1 and 255")));
    }

    @Test
    void invalidFieldsAreReportedTogetherInSnakeCase() throws Exception {
        postJson("""
                { "type": "CARD", "card_id": "", "user_id": "113411", "amount": 100, "currency": "usd",
                  "merchant": { "name": "Amazon", "merchant_id": "" }, "mcc_code": 5411 }""", "k-1")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.type").value("https://api.payments.example/errors/validation"))
                .andExpect(jsonPath("$.detail").value("3 fields are invalid"))
                .andExpect(jsonPath("$.errors", hasSize(3)))
                .andExpect(jsonPath("$.errors[0].field").value("card_id"))
                .andExpect(jsonPath("$.errors[1].field").value("currency"))
                .andExpect(jsonPath("$.errors[2].field").value("merchant.merchant_id"));
    }

    @Test
    void unknownTypeIs400() throws Exception {
        postJson("""
                { "type": "CRYPTO", "amount": 10, "currency": "USD" }""", "k-1")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail", containsString("expected one of CARD, BANK_TRANSFER, P2P")));
    }

    @Test
    void unknownFieldIs400WithItsName() throws Exception {
        postJson("""
                { "type": "P2P", "sender_id": "113411", "recipient_id": "113412",
                  "ammount": 50, "currency": "USD" }""", "k-1")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Unknown field 'ammount'"));
    }

    @Test
    void wrongValueTypeIs400() throws Exception {
        postJson("""
                { "type": "P2P", "sender_id": "113411", "recipient_id": "113412",
                  "amount": "fifty", "currency": "USD" }""", "k-1")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail", containsString("amount")));
    }

    @Test
    void malformedJsonIs400() throws Exception {
        postJson("{ not json", "k-1")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Malformed JSON body"));
    }

    @Test
    void domainRulesAre400() throws Exception {
        postJson(CARD_JSON.replace("\"amount\": 100", "\"amount\": 100.999"), "k-1")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("USD allows at most 2 decimals"));
    }

    @Test
    void domainErrorsFromTheUseCaseAre400() throws Exception {
        // Por ejemplo, la regla del P2P a uno mismo, que vive en Transaction.create() dentro del caso de uso
        when(createTransaction.execute(any(), any()))
                .thenThrow(new DomainValidationException("sender_id and recipient_id must be different"));

        postJson("""
                { "type": "P2P", "sender_id": "113411", "recipient_id": "113411",
                  "amount": 50, "currency": "USD" }""", "k-1")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("sender_id and recipient_id must be different"));
    }

    // ---------- 404, 409, 422, 500 ----------

    @Test
    void unknownTransactionIs404() throws Exception {
        when(getTransaction.execute("nope")).thenThrow(new TransactionNotFoundException("nope"));

        mvc.perform(get("/api/v1/transactions/nope"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("Transaction not found"));
    }

    @Test
    void keyReusedWithAnotherRequestIs422() throws Exception {
        when(createTransaction.execute(any(), any())).thenThrow(new IdempotencyKeyConflictException("k-1"));

        postJson(CARD_JSON, "k-1")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.type").value("https://api.payments.example/errors/idempotency-key-reused"));
    }

    @Test
    void unexpectedErrorsAre500WithoutLeakingDetails() throws Exception {
        when(createTransaction.execute(any(), any()))
                .thenThrow(new IllegalStateException("connection to db-prod-01 failed: password=secret"));

        postJson(CARD_JSON, "k-1")
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.detail").value("An unexpected error occurred"))
                .andExpect(content -> org.assertj.core.api.Assertions
                        .assertThat(content.getResponse().getContentAsString()).doesNotContain("secret", "db-prod"));
    }
}
