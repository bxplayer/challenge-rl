package com.challenge.payments.infrastructure.gateway;

import com.challenge.payments.domain.model.Merchant;
import com.challenge.payments.domain.model.Money;
import com.challenge.payments.domain.model.OperationReference;
import com.challenge.payments.domain.port.CardNetwork;
import com.challenge.payments.domain.port.GatewayResult;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.math.BigDecimal;

/** Adaptador de {@link CardNetwork} por HTTP (en local y en Docker, contra WireMock). */
public class HttpCardNetwork implements CardNetwork {

    private final GatewayHttp http;

    public HttpCardNetwork(GatewayProperties.Endpoint endpoint, GatewayProperties.Resilience resilience) {
        this.http = new GatewayHttp(endpoint, resilience, "card network");
    }

    GatewayHttp http() {
        return http;
    }

    @Override
    public GatewayResult authorize(OperationReference reference, String cardId, Money amount, Merchant merchant,
                                   int mccCode) {
        var body = new AuthorizeRequest(cardId, amount.amount(), amount.currency().getCurrencyCode(),
                new MerchantBody(merchant.name(), merchant.merchantId()), mccCode);
        return http.post("/card-network/authorizations", reference, body, AuthorizeResponse.class,
                AuthorizeResponse::authorizationId);
    }

    @Override
    public GatewayResult capture(OperationReference reference, String authorizationId, Money amount) {
        var body = new CaptureRequest(authorizationId, amount.amount(), amount.currency().getCurrencyCode());
        return http.post("/card-network/captures", reference, body, CaptureResponse.class, CaptureResponse::captureId);
    }

    @Override
    public GatewayResult voidAuthorization(OperationReference reference, String authorizationId) {
        return http.post("/card-network/voids", reference, new VoidRequest(authorizationId), VoidResponse.class,
                VoidResponse::voidId);
    }

    // Contrato HTTP con la red de tarjetas (snake_case explícito, independiente de la configuración de la API)

    record AuthorizeRequest(@JsonProperty("card_id") String cardId, @JsonProperty("amount") BigDecimal amount,
                            @JsonProperty("currency") String currency, @JsonProperty("merchant") MerchantBody merchant,
                            @JsonProperty("mcc_code") int mccCode) {
    }

    record MerchantBody(@JsonProperty("name") String name, @JsonProperty("merchant_id") String merchantId) {
    }

    record AuthorizeResponse(@JsonProperty("authorization_id") String authorizationId) {
    }

    record CaptureRequest(@JsonProperty("authorization_id") String authorizationId,
                          @JsonProperty("amount") BigDecimal amount, @JsonProperty("currency") String currency) {
    }

    record CaptureResponse(@JsonProperty("capture_id") String captureId) {
    }

    record VoidRequest(@JsonProperty("authorization_id") String authorizationId) {
    }

    record VoidResponse(@JsonProperty("void_id") String voidId) {
    }
}
