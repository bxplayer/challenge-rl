package com.challenge.payments.infrastructure.fx;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Molde de la tabla {@code fx_rates}: una fila por moneda, con cuánto vale 1 USD en esa moneda. Solo lectura. */
@Entity
@Table(name = "fx_rates")
class FxRateEntity {

    @Id
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(length = 3)
    private String currency;

    @Column(name = "rate_per_usd", nullable = false, precision = 24, scale = 12)
    private BigDecimal ratePerUsd;

    @Column(name = "published_at", nullable = false)
    private Instant publishedAt;

    protected FxRateEntity() {
        // requerido por JPA
    }

    BigDecimal getRatePerUsd() {
        return ratePerUsd;
    }

    Instant getPublishedAt() {
        return publishedAt;
    }
}
