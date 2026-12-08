package com.challenge.payments.infrastructure.persistence;

import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;

/** Lo usa el relay del outbox (infrastructure/messaging) para tomar los eventos pendientes. */
public interface OutboxEventJpaRepository extends JpaRepository<OutboxEventEntity, UUID> {

    /**
     * Un lote de eventos pendientes, bloqueados para esta transacción. Con {@code lock.timeout = -2} Hibernate
     * agrega SKIP LOCKED: otra instancia del relay salta estas filas en lugar de esperarlas, y toma las siguientes.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "-2"))
    @Query("SELECT e FROM OutboxEventEntity e WHERE e.sentAt IS NULL ORDER BY e.createdAt")
    List<OutboxEventEntity> lockPending(Limit limit);
}
