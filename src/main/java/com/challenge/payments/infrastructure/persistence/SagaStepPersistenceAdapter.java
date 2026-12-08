package com.challenge.payments.infrastructure.persistence;

import com.challenge.payments.domain.model.StepRecord;
import com.challenge.payments.domain.port.SagaStepRepository;
import jakarta.persistence.EntityManager;
import java.util.List;
import org.springframework.stereotype.Repository;

/** Adaptador de {@link SagaStepRepository} sobre la tabla transaction_steps. */
@Repository
class SagaStepPersistenceAdapter implements SagaStepRepository {

    private final TransactionStepJpaRepository jpa;
    private final EntityManager entityManager;

    SagaStepPersistenceAdapter(TransactionStepJpaRepository jpa, EntityManager entityManager) {
        this.jpa = jpa;
        this.entityManager = entityManager;
    }

    @Override
    public void save(StepRecord record) {
        // persist + flush: siempre un INSERT. Si el paso ya estaba anotado, la clave primaria lo rechaza ahora
        entityManager.persist(new TransactionStepEntity(record.transactionId(), record.step(),
                record.approved() ? TransactionStepEntity.APPROVED : TransactionStepEntity.DECLINED,
                record.externalReference(), record.detail(), record.recordedAt()));
        entityManager.flush();
    }

    @Override
    public List<StepRecord> findByTransactionId(String transactionId) {
        return jpa.findByTransactionIdOrderByCreatedAtAsc(transactionId).stream()
                .map(e -> new StepRecord(e.getTransactionId(), e.getStep(),
                        TransactionStepEntity.APPROVED.equals(e.getOutcome()),
                        e.getExternalReference(), e.getDetail(), e.getCreatedAt()))
                .toList();
    }
}
