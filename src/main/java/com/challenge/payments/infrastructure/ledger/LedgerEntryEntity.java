package com.challenge.payments.infrastructure.ledger;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Molde de la tabla {@code ledger_entries}: un movimiento por operación, con la referencia (transacción:paso) como
 * clave primaria. Se anotan también los rechazos. Nunca se modifica ni se borra.
 */
@Entity
@Table(name = "ledger_entries")
class LedgerEntryEntity {

    static final String APPROVED = "APPROVED";
    static final String DECLINED = "DECLINED";

    @Id
    @Column(length = 100)
    private String reference;

    @Column(name = "user_id", nullable = false, length = 64)
    private String userId;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(nullable = false, length = 3)
    private String currency;

    @Column(name = "entry_type", nullable = false, length = 10)
    private String entryType;

    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal amount;

    @Column(nullable = false, length = 10)
    private String outcome;

    @Column(length = 255)
    private String detail;

    @Column(name = "refunds_reference", length = 100)
    private String refundsReference;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected LedgerEntryEntity() {
        // requerido por JPA
    }

    LedgerEntryEntity(String reference, String userId, String currency, String entryType, BigDecimal amount,
                      String declinedReason, String refundsReference, Instant createdAt) {
        this.reference = reference;
        this.userId = userId;
        this.currency = currency;
        this.entryType = entryType;
        this.amount = amount;
        this.outcome = declinedReason == null ? APPROVED : DECLINED;
        this.detail = declinedReason;
        this.refundsReference = refundsReference;
        this.createdAt = createdAt;
    }

    String getReference() {
        return reference;
    }

    String getUserId() {
        return userId;
    }

    String getCurrency() {
        return currency;
    }

    String getEntryType() {
        return entryType;
    }

    BigDecimal getAmount() {
        return amount;
    }

    boolean isApproved() {
        return APPROVED.equals(outcome);
    }

    String getDetail() {
        return detail;
    }
}
