package com.challenge.payments.domain.model;

/**
 * Datos propios de cada tipo de pago. Es sellada: los únicos tipos posibles son los que lista {@code permits}.
 */
public sealed interface TransactionDetails permits CardDetails, BankTransferDetails, P2PDetails {

    TransactionType type();
}
