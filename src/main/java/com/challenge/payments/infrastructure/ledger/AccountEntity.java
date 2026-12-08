package com.challenge.payments.infrastructure.ledger;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Molde de la tabla {@code accounts}: una cuenta por usuario y moneda.
 * Los saldos no se cambian cargando la entidad y guardándola, sino con UPDATE condicionados en
 * {@link AccountJpaRepository}: así dos operaciones simultáneas no se pisan.
 */
@Entity
@Table(name = "accounts")
@IdClass(AccountEntity.Key.class)
class AccountEntity {

    static final String BLOCKED = "BLOCKED";

    @Id
    @Column(name = "user_id", length = 64)
    private String userId;

    @Id
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(length = 3)
    private String currency;

    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal balance;

    @Column(nullable = false, length = 20)
    private String status;

    @Column(name = "is_primary", nullable = false)
    private boolean primary;

    @Column(nullable = false)
    private long version;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected AccountEntity() {
        // requerido por JPA
    }

    String getUserId() {
        return userId;
    }

    String getCurrency() {
        return currency;
    }

    BigDecimal getBalance() {
        return balance;
    }

    String getStatus() {
        return status;
    }

    boolean isPrimary() {
        return primary;
    }

    /** Clave compuesta: JPA exige una clase con equals y hashCode. */
    static class Key implements Serializable {

        private String userId;
        private String currency;

        protected Key() {
        }

        Key(String userId, String currency) {
            this.userId = userId;
            this.currency = currency;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Key other
                    && Objects.equals(userId, other.userId)
                    && Objects.equals(currency, other.currency);
        }

        @Override
        public int hashCode() {
            return Objects.hash(userId, currency);
        }
    }
}
