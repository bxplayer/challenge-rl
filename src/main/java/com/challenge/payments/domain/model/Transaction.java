package com.challenge.payments.domain.model;

import com.challenge.payments.domain.exception.InvalidStatusTransitionException;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Una transacción de pago. Nace en {@link TransactionStatus#PENDING} y solo cambia de estado
 * por transiciones válidas de la máquina de estados.
 */
public class Transaction {

    private final String id;
    private final String userId;
    private final Money amount;
    private final TransactionDetails details;
    private final Instant createdAt;
    // Conversión congelada al crear el pago; null si se cobra en la misma moneda del pago
    private final FxQuote fx;
    private TransactionStatus status;
    private Instant updatedAt;
    // Versión para optimistic locking: null mientras la transacción no se guardó nunca
    private final Long version;

    private Transaction(String id, String userId, Money amount, TransactionDetails details, FxQuote fx,
                        TransactionStatus status, Instant createdAt, Instant updatedAt, Long version) {
        Require.notBlank(id, "id");
        Require.notBlank(userId, "user_id");
        this.id = id;
        this.userId = userId;
        this.amount = Require.notNull(amount, "amount");
        this.details = Require.notNull(details, "details");
        if (fx != null) {
            // La tarjeta no se convierte acá: la plata está en el banco emisor y convierte la red de tarjetas
            Require.isTrue(!(details instanceof CardDetails), "a card payment is not converted");
            Require.isTrue(fx.requested().equals(amount), "the quote must convert the payment amount");
        }
        this.fx = fx;
        this.status = Require.notNull(status, "status");
        this.createdAt = Require.notNull(createdAt, "created_at");
        this.updatedAt = Require.notNull(updatedAt, "updated_at");
        this.version = version;
    }

    /** Crea una transacción nueva: siempre en PENDING y con un id nuevo. */
    public static Transaction create(String userId, Money amount, TransactionDetails details, Clock clock) {
        return create(userId, amount, details, null, clock);
    }

    /** Crea una transacción nueva que se cobra convertida según la cotización congelada {@code fx}. */
    public static Transaction create(String userId, Money amount, TransactionDetails details, FxQuote fx,
                                     Clock clock) {
        if (details instanceof P2PDetails p2p) {
            Require.isTrue(!p2p.recipientId().equals(userId), "sender_id and recipient_id must be different");
        }
        Instant now = clock.instant();
        return new Transaction(UUID.randomUUID().toString(), userId, amount, details, fx,
                TransactionStatus.PENDING, now, now, null);
    }

    /** Reconstruye una transacción ya guardada (lo usa la capa de persistencia). */
    public static Transaction restore(String id, String userId, Money amount, TransactionDetails details,
                                      TransactionStatus status, Instant createdAt, Instant updatedAt,
                                      long version) {
        return restore(id, userId, amount, details, null, status, createdAt, updatedAt, version);
    }

    /** Reconstruye una transacción ya guardada, con su cotización congelada si la tenía. */
    public static Transaction restore(String id, String userId, Money amount, TransactionDetails details,
                                      FxQuote fx, TransactionStatus status, Instant createdAt,
                                      Instant updatedAt, long version) {
        return new Transaction(id, userId, amount, details, fx, status, createdAt, updatedAt, version);
    }

    public void markProcessing(Clock clock) {
        transitionTo(TransactionStatus.PROCESSING, clock);
    }

    public void markCompleted(Clock clock) {
        transitionTo(TransactionStatus.COMPLETED, clock);
    }

    public void markFailed(Clock clock) {
        transitionTo(TransactionStatus.FAILED, clock);
    }

    public void markCompensating(Clock clock) {
        transitionTo(TransactionStatus.COMPENSATING, clock);
    }

    public void markReversed(Clock clock) {
        transitionTo(TransactionStatus.REVERSED, clock);
    }

    public void markCompensationFailed(Clock clock) {
        transitionTo(TransactionStatus.COMPENSATION_FAILED, clock);
    }

    private void transitionTo(TransactionStatus next, Clock clock) {
        if (!status.canTransitionTo(next)) {
            throw new InvalidStatusTransitionException(id, status, next);
        }
        this.status = next;
        this.updatedAt = clock.instant();
    }

    /** El otro usuario involucrado: solo existe en P2P (el receptor). */
    public Optional<String> counterpartyId() {
        if (details instanceof P2PDetails p2p) {
            return Optional.of(p2p.recipientId());
        }
        return Optional.empty();
    }

    public TransactionType type() {
        return details.type();
    }

    public String id() {
        return id;
    }

    /** Dueño de la transacción: user_id en tarjeta y transferencia, sender_id en P2P. */
    public String userId() {
        return userId;
    }

    public Money amount() {
        return amount;
    }

    /** La conversión congelada; vacía si el pago se cobra en su propia moneda. */
    public Optional<FxQuote> fx() {
        return Optional.ofNullable(fx);
    }

    /** Lo que sale de la cuenta del usuario: el monto convertido si hubo conversión, si no el del pago. */
    public Money chargedAmount() {
        return fx == null ? amount : fx.charged();
    }

    public TransactionDetails details() {
        return details;
    }

    public TransactionStatus status() {
        return status;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public Instant updatedAt() {
        return updatedAt;
    }

    /** Vacío si la transacción todavía no se guardó. */
    public Optional<Long> version() {
        return Optional.ofNullable(version);
    }
}
