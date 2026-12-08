package com.challenge.payments.infrastructure.ledger;

import org.springframework.data.jpa.repository.JpaRepository;

interface LedgerEntryJpaRepository extends JpaRepository<LedgerEntryEntity, String> {
}
