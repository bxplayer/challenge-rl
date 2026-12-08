package com.challenge.payments.infrastructure.fx;

import org.springframework.data.jpa.repository.JpaRepository;

interface FxRateJpaRepository extends JpaRepository<FxRateEntity, String> {
}
