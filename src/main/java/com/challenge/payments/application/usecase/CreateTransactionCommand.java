package com.challenge.payments.application.usecase;

import com.challenge.payments.domain.model.Money;
import com.challenge.payments.domain.model.TransactionDetails;

/**
 * Lo que la API le pasa al caso de uso para crear una transacción, ya traducido a tipos del dominio.
 *
 * @param userId dueño de la transacción (user_id en tarjeta y transferencia, sender_id en P2P)
 */
public record CreateTransactionCommand(String userId, Money amount, TransactionDetails details) {
}
