package com.challenge.payments.infrastructure.persistence;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

interface TransactionStepJpaRepository extends JpaRepository<TransactionStepEntity, TransactionStepEntity.Key> {

    List<TransactionStepEntity> findByTransactionIdOrderByCreatedAtAsc(String transactionId);
}
