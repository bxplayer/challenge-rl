package com.challenge.payments.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;

/** Molde de la tabla {@code transaction_steps}. Su clave primaria es (transaction_id, step). */
@Entity
@Table(name = "transaction_steps")
@IdClass(TransactionStepEntity.Key.class)
public class TransactionStepEntity {

    static final String APPROVED = "APPROVED";
    static final String DECLINED = "DECLINED";

    @Id
    @Column(name = "transaction_id", length = 64)
    private String transactionId;

    @Id
    @Column(name = "step", length = 30)
    private String step;

    @Column(name = "outcome", nullable = false, length = 20)
    private String outcome;

    @Column(name = "external_reference", length = 100)
    private String externalReference;

    @Column(name = "detail", length = 255)
    private String detail;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected TransactionStepEntity() {
        // requerido por JPA
    }

    TransactionStepEntity(String transactionId, String step, String outcome, String externalReference,
                          String detail, Instant createdAt) {
        this.transactionId = transactionId;
        this.step = step;
        this.outcome = outcome;
        this.externalReference = externalReference;
        this.detail = detail;
        this.createdAt = createdAt;
    }

    String getTransactionId() {
        return transactionId;
    }

    String getStep() {
        return step;
    }

    String getOutcome() {
        return outcome;
    }

    String getExternalReference() {
        return externalReference;
    }

    String getDetail() {
        return detail;
    }

    Instant getCreatedAt() {
        return createdAt;
    }

    /** Clave compuesta: JPA exige una clase con equals y hashCode. */
    public static class Key implements Serializable {

        private String transactionId;
        private String step;

        protected Key() {
        }

        Key(String transactionId, String step) {
            this.transactionId = transactionId;
            this.step = step;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Key other
                    && Objects.equals(transactionId, other.transactionId)
                    && Objects.equals(step, other.step);
        }

        @Override
        public int hashCode() {
            return Objects.hash(transactionId, step);
        }
    }
}
