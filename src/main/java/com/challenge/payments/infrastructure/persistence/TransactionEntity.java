package com.challenge.payments.infrastructure.persistence;

import com.challenge.payments.domain.model.TransactionStatus;
import com.challenge.payments.domain.model.TransactionType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Molde de la tabla {@code transactions}. Sin lógica: las reglas viven en el dominio.
 */
@Entity
@Table(name = "transactions")
public class TransactionEntity {

    @Id
    private String id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TransactionType type;

    @Column(name = "user_id", nullable = false, length = 64)
    private String userId;

    @Column(name = "counterparty_id", length = 64)
    private String counterpartyId;

    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal amount;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(nullable = false, length = 3)
    private String currency;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TransactionStatus status;

    // JSON con los datos propios del tipo; Hibernate lo envía como jsonb
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    private String details;

    // Cotización congelada (V4): las cuatro columnas son null si el pago no se convierte
    @Column(name = "fx_charged_amount", precision = 19, scale = 4)
    private BigDecimal fxChargedAmount;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "fx_charged_currency", length = 3)
    private String fxChargedCurrency;

    @Column(name = "fx_rate", precision = 24, scale = 12)
    private BigDecimal fxRate;

    @Column(name = "fx_rate_published_at")
    private Instant fxRatePublishedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    private Long version;

    protected TransactionEntity() {
        // requerido por JPA
    }

    TransactionEntity(String id, TransactionType type, String userId, String counterpartyId, BigDecimal amount,
                      String currency, TransactionStatus status, String details, BigDecimal fxChargedAmount,
                      String fxChargedCurrency, BigDecimal fxRate, Instant fxRatePublishedAt, Instant createdAt,
                      Instant updatedAt, Long version) {
        this.id = id;
        this.type = type;
        this.userId = userId;
        this.counterpartyId = counterpartyId;
        this.amount = amount;
        this.currency = currency;
        this.status = status;
        this.details = details;
        this.fxChargedAmount = fxChargedAmount;
        this.fxChargedCurrency = fxChargedCurrency;
        this.fxRate = fxRate;
        this.fxRatePublishedAt = fxRatePublishedAt;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        this.version = version;
    }

    String getId() {
        return id;
    }

    TransactionType getType() {
        return type;
    }

    String getUserId() {
        return userId;
    }

    String getCounterpartyId() {
        return counterpartyId;
    }

    BigDecimal getAmount() {
        return amount;
    }

    String getCurrency() {
        return currency;
    }

    TransactionStatus getStatus() {
        return status;
    }

    String getDetails() {
        return details;
    }

    BigDecimal getFxChargedAmount() {
        return fxChargedAmount;
    }

    String getFxChargedCurrency() {
        return fxChargedCurrency;
    }

    BigDecimal getFxRate() {
        return fxRate;
    }

    Instant getFxRatePublishedAt() {
        return fxRatePublishedAt;
    }

    Instant getCreatedAt() {
        return createdAt;
    }

    Instant getUpdatedAt() {
        return updatedAt;
    }

    Long getVersion() {
        return version;
    }
}
