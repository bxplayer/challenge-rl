package com.challenge.payments.domain.model;

public record Merchant(String name, String merchantId) {

    public Merchant {
        Require.notBlank(name, "merchant.name");
        Require.notBlank(merchantId, "merchant.merchant_id");
    }
}
