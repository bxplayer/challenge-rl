package com.challenge.payments.domain.model;

import java.math.BigDecimal;
import java.util.Currency;

/**
 * La cuenta de un usuario en una moneda (un "bolsillo" de su billetera).
 *
 * @param primary la cuenta desde la que se convierte cuando el usuario paga en una moneda que no tiene
 */
public record Account(String userId, Currency currency, BigDecimal balance, Status status, boolean primary) {

    public enum Status { ACTIVE, BLOCKED }

    public Account {
        Require.notBlank(userId, "user_id");
        Require.notNull(currency, "currency");
        Require.notNull(balance, "balance");
        Require.notNull(status, "status");
        Require.isTrue(balance.signum() >= 0, "balance cannot be negative");
    }
}
