package com.challenge.payments.infrastructure.ledger;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface AccountJpaRepository extends JpaRepository<AccountEntity, AccountEntity.Key> {

    /** Las cuentas de un usuario, la principal primero. */
    @Query("SELECT a FROM AccountEntity a WHERE a.userId = :userId ORDER BY a.primary DESC, a.currency")
    List<AccountEntity> findByUser(@Param("userId") String userId);

    /**
     * Débito en un único UPDATE condicionado al saldo y al estado: si dos débitos llegan a la vez, la base los
     * ordena y el segundo no pasa si ya no alcanza. Devuelve 1 si se debitó, 0 si no.
     */
    @Modifying
    @Query("""
            UPDATE AccountEntity a
            SET a.balance = a.balance - :amount, a.version = a.version + 1, a.updatedAt = :now
            WHERE a.userId = :userId AND a.currency = :currency
              AND a.status = 'ACTIVE' AND a.balance >= :amount""")
    int debit(@Param("userId") String userId, @Param("currency") String currency,
              @Param("amount") BigDecimal amount, @Param("now") Instant now);

    /** Suma al saldo sin mirar el estado (un crédito ya validado o una devolución). Devuelve 1 si existía la cuenta. */
    @Modifying
    @Query("""
            UPDATE AccountEntity a
            SET a.balance = a.balance + :amount, a.version = a.version + 1, a.updatedAt = :now
            WHERE a.userId = :userId AND a.currency = :currency""")
    int add(@Param("userId") String userId, @Param("currency") String currency,
            @Param("amount") BigDecimal amount, @Param("now") Instant now);
}
