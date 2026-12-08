package com.challenge.payments.infrastructure.persistence;

import com.challenge.payments.domain.model.IdempotencyRecord;
import com.challenge.payments.domain.port.DuplicateIdempotencyKeyException;
import com.challenge.payments.domain.port.IdempotencyRepository;
import jakarta.persistence.EntityManager;
import java.util.Optional;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.stereotype.Repository;

/**
 * Adaptador de {@link IdempotencyRepository}. Traduce la violación de la clave primaria de
 * idempotency_keys en {@link DuplicateIdempotencyKeyException}.
 */
@Repository
class IdempotencyPersistenceAdapter implements IdempotencyRepository {

    private static final String PRIMARY_KEY = "idempotency_keys_pkey";

    private final IdempotencyKeyJpaRepository jpa;
    private final EntityManager entityManager;

    IdempotencyPersistenceAdapter(IdempotencyKeyJpaRepository jpa, EntityManager entityManager) {
        this.jpa = jpa;
        this.entityManager = entityManager;
    }

    @Override
    public Optional<IdempotencyRecord> find(String userId, String key) {
        return jpa.findById(new IdempotencyKeyEntity.Key(userId, key))
                .map(e -> new IdempotencyRecord(e.getUserId(), e.getIdempotencyKey(), e.getRequestHash(),
                        e.getTransactionId(), e.getCreatedAt()));
    }

    @Override
    public void save(IdempotencyRecord record) {
        try {
            // persist + flush: siempre un INSERT, ejecutado ahora para detectar el duplicado en este punto
            entityManager.persist(new IdempotencyKeyEntity(record.userId(), record.key(), record.requestHash(),
                    record.transactionId(), record.createdAt()));
            entityManager.flush();
        } catch (RuntimeException e) {
            if (violates(e, PRIMARY_KEY)) {
                throw new DuplicateIdempotencyKeyException(record.userId(), record.key(), e);
            }
            throw e;
        }
    }

    private static boolean violates(Throwable error, String constraint) {
        for (Throwable t = error; t != null; t = t.getCause()) {
            if (t instanceof ConstraintViolationException cve && constraint.equalsIgnoreCase(cve.getConstraintName())) {
                return true;
            }
        }
        return false;
    }
}
