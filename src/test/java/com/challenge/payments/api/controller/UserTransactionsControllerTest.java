package com.challenge.payments.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.challenge.payments.api.mapper.TransactionApiMapper;
import com.challenge.payments.api.sse.SseEmitterRegistry;
import com.challenge.payments.application.usecase.SearchTransactionsUseCase;
import com.challenge.payments.domain.model.BankTransferDetails;
import com.challenge.payments.domain.model.CardDetails;
import com.challenge.payments.domain.model.Merchant;
import com.challenge.payments.domain.model.Money;
import com.challenge.payments.domain.model.P2PDetails;
import com.challenge.payments.domain.model.PageRequest;
import com.challenge.payments.domain.model.PageResult;
import com.challenge.payments.domain.model.SortDirection;
import com.challenge.payments.domain.model.SortField;
import com.challenge.payments.domain.model.Transaction;
import com.challenge.payments.domain.model.TransactionDetails;
import com.challenge.payments.domain.model.TransactionSearchCriteria;
import com.challenge.payments.domain.model.TransactionStatus;
import com.challenge.payments.domain.model.TransactionType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Currency;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@WebMvcTest(UserTransactionsController.class)
@Import({TransactionApiMapper.class, SseEmitterRegistry.class})
class UserTransactionsControllerTest {

    private static final String URL = "/api/v1/users/113411/transactions";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private SearchTransactionsUseCase searchTransactions;

    private static Transaction stored(String id, String user, String amount, String currency, String at,
                                      TransactionDetails details) {
        Instant created = Instant.parse(at);
        return Transaction.restore(id, user, Money.of(new BigDecimal(amount), currency), details,
                TransactionStatus.COMPLETED, created, created, 0L);
    }

    private ResultActions list(String query) throws Exception {
        return mvc.perform(get(URL + query));
    }

    /** Ejecuta el request y devuelve lo que recibió el caso de uso. */
    private Object[] captured(String query) throws Exception {
        when(searchTransactions.execute(any(), any())).thenReturn(new PageResult<>(List.of(), 0, 20, 0));
        list(query).andExpect(status().isOk());
        ArgumentCaptor<TransactionSearchCriteria> criteria = ArgumentCaptor.forClass(TransactionSearchCriteria.class);
        ArgumentCaptor<PageRequest> page = ArgumentCaptor.forClass(PageRequest.class);
        verify(searchTransactions).execute(criteria.capture(), page.capture());
        return new Object[] {criteria.getValue(), page.getValue()};
    }

    // ---------- Respuesta ----------

    @Test
    void returnsAPageWithEachTransactionInItsStatementFormat() throws Exception {
        when(searchTransactions.execute(any(), any())).thenReturn(new PageResult<>(List.of(
                stored("abc123", "113411", "100", "USD", "2024-10-15T10:20:00Z",
                        new CardDetails("43211234", new Merchant("Amazon", "12309"), 5411)),
                stored("ghi789", "113411", "50", "USD", "2024-10-14T15:30:45Z",
                        new P2PDetails("113412", "Cena en restaurante")),
                stored("def456", "113411", "250", "EUR", "2024-10-14T08:45:30Z",
                        new BankTransferDetails("BANK123", "DE89370400440532013000"))),
                0, 20, 3));

        list("")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].payment_id").value("abc123"))
                .andExpect(jsonPath("$.content[1].transfer_id").value("ghi789"))
                .andExpect(jsonPath("$.content[1].sender_id").value("113411"))
                .andExpect(jsonPath("$.content[2].transaction_id").value("def456"))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.total_elements").value(3))
                .andExpect(jsonPath("$.total_pages").value(1));
    }

    // ---------- Parámetros → criterios ----------

    @Test
    void withoutParametersItIsTheFirstPageNewestFirst() throws Exception {
        Object[] args = captured("");

        assertThat(args[0]).isEqualTo(TransactionSearchCriteria.forUser("113411"));
        assertThat(args[1]).isEqualTo(PageRequest.firstPage());
    }

    @Test
    void translatesEveryFilter() throws Exception {
        Object[] args = captured("?type=P2P&type=CARD&status=COMPLETED&currency=USD,EUR"
                + "&from=2024-10-01T00:00:00Z&to=2024-10-31T23:59:59Z&min_amount=10&max_amount=500"
                + "&q=restaurante&sort=amount,asc&page=2&size=5");

        TransactionSearchCriteria criteria = (TransactionSearchCriteria) args[0];
        assertThat(criteria.userId()).isEqualTo("113411");
        assertThat(criteria.types()).containsExactlyInAnyOrder(TransactionType.P2P, TransactionType.CARD);
        assertThat(criteria.statuses()).containsExactly(TransactionStatus.COMPLETED);
        assertThat(criteria.currencies()).containsExactlyInAnyOrder(Currency.getInstance("USD"),
                Currency.getInstance("EUR"));
        assertThat(criteria.from()).isEqualTo(Instant.parse("2024-10-01T00:00:00Z"));
        assertThat(criteria.to()).isEqualTo(Instant.parse("2024-10-31T23:59:59Z"));
        assertThat(criteria.minAmount()).isEqualByComparingTo("10");
        assertThat(criteria.maxAmount()).isEqualByComparingTo("500");
        assertThat(criteria.searchText()).contains("restaurante");
        assertThat(args[1]).isEqualTo(new PageRequest(2, 5, SortField.AMOUNT, SortDirection.ASC));
    }

    @Test
    void sortWithoutDirectionIsAscendingAndFieldNamesIgnoreCase() throws Exception {
        assertThat(captured("?sort=STATUS")[1])
                .isEqualTo(new PageRequest(0, 20, SortField.STATUS, SortDirection.ASC));
    }

    // ---------- 400 ----------

    @Test
    void unknownParameterIs400() throws Exception {
        list("?staus=COMPLETED")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail", containsString("Unknown parameter 'staus'")))
                .andExpect(jsonPath("$.detail", containsString("allowed: currency, from, max_amount")));
        verify(searchTransactions, never()).execute(any(), any());
    }

    @Test
    void invalidEnumListsTheAllowedValues() throws Exception {
        list("?type=CARD&type=CRYPTO")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail", containsString("for parameter 'type'")))
                .andExpect(jsonPath("$.detail", containsString("expected one of CARD, BANK_TRANSFER, P2P")));
    }

    @Test
    void invalidDateShowsTheExpectedFormat() throws Exception {
        list("?from=ayer")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail", containsString("parameter 'from'")))
                .andExpect(jsonPath("$.detail", containsString("ISO-8601")));
    }

    @Test
    void nonNumericValuesAre400() throws Exception {
        list("?page=abc").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Invalid value 'abc' for parameter 'page'"));
        list("?min_amount=ten").andExpect(status().isBadRequest());
    }

    @Test
    void domainRulesOnParametersAre400() throws Exception {
        list("?from=2024-10-31T00:00:00Z&to=2024-10-01T00:00:00Z").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("from must not be after to"));
        list("?min_amount=500&max_amount=10").andExpect(status().isBadRequest());
        list("?size=101").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("size must be between 1 and 100"));
        list("?page=-1").andExpect(status().isBadRequest());
        list("?currency=ZZZ").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("invalid ISO 4217 currency: ZZZ"));
        list("?q=" + "x".repeat(101)).andExpect(status().isBadRequest());
    }

    @Test
    void invalidSortIs400() throws Exception {
        list("?sort=card_id").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail", containsString("field one of created_at, amount, status")));
        list("?sort=amount,up").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Invalid sort direction 'up'; expected asc or desc"));
    }
}
