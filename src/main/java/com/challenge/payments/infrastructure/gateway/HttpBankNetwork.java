package com.challenge.payments.infrastructure.gateway;

import com.challenge.payments.domain.model.Money;
import com.challenge.payments.domain.model.OperationReference;
import com.challenge.payments.domain.port.BankNetwork;
import com.challenge.payments.domain.port.GatewayResult;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.math.BigDecimal;

/** Adaptador de {@link BankNetwork} por HTTP (en local y en Docker, contra WireMock). */
public class HttpBankNetwork implements BankNetwork {

    private final GatewayHttp http;

    public HttpBankNetwork(GatewayProperties.Endpoint endpoint, GatewayProperties.Resilience resilience) {
        this.http = new GatewayHttp(endpoint, resilience, "bank network");
    }

    GatewayHttp http() {
        return http;
    }

    @Override
    public GatewayResult send(OperationReference reference, String bankCode, String recipientAccount, Money amount) {
        var body = new TransferRequest(bankCode, recipientAccount, amount.amount(), amount.currency().getCurrencyCode());
        return http.post("/bank-network/transfers", reference, body, TransferResponse.class,
                TransferResponse::transferId);
    }

    record TransferRequest(@JsonProperty("bank_code") String bankCode,
                           @JsonProperty("recipient_account") String recipientAccount,
                           @JsonProperty("amount") BigDecimal amount, @JsonProperty("currency") String currency) {
    }

    record TransferResponse(@JsonProperty("transfer_id") String transferId) {
    }
}
