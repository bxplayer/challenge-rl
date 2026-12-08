package com.challenge.payments.infrastructure.ledger;

import com.challenge.payments.domain.model.Money;
import com.challenge.payments.domain.model.OperationReference;
import com.challenge.payments.domain.port.GatewayResult;
import com.challenge.payments.domain.port.GatewayUnavailableException;
import com.challenge.payments.domain.port.Ledger;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceException;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.function.Supplier;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Ledger con saldos reales: las cuentas (accounts) y el libro de movimientos (ledger_entries).
 * <ul>
 *   <li>Cada operación corre en su propia transacción de base: mueve el saldo y anota el movimiento juntos.</li>
 *   <li>Idempotente por referencia: si la referencia ya está anotada, se devuelve el mismo resultado sin volver a
 *       mover plata. Se anotan también los rechazos: un débito rechazado sigue rechazado aunque después entre plata.</li>
 *   <li>El débito es un único UPDATE condicionado al saldo ({@link AccountJpaRepository#debit}): dos débitos
 *       simultáneos no pueden dejarlo negativo, y el CHECK (balance &gt;= 0) de la tabla es la última barrera.</li>
 *   <li>Si la base falla, lanza {@link GatewayUnavailableException}: la saga lo reintenta como a cualquier sistema
 *       que no responde.</li>
 * </ul>
 */
@Component
class AccountLedger implements Ledger {

    static final String INSUFFICIENT_FUNDS = "insufficient funds";
    static final String ACCOUNT_NOT_FOUND = "account not found";
    static final String ACCOUNT_BLOCKED = "account blocked";
    static final String RECIPIENT_NOT_FOUND = "recipient account not found";
    static final String RECIPIENT_BLOCKED = "recipient account blocked";
    static final String NO_ACCOUNT_IN_CURRENCY = "recipient has no account in that currency";

    private static final String ENTRY_PRIMARY_KEY = "ledger_entries_pkey";

    private final AccountJpaRepository accounts;
    private final LedgerEntryJpaRepository entries;
    private final EntityManager entityManager;
    private final TransactionTemplate dbTransaction;
    private final Clock clock;

    AccountLedger(AccountJpaRepository accounts, LedgerEntryJpaRepository entries, EntityManager entityManager,
                  TransactionTemplate dbTransaction, Clock clock) {
        this.accounts = accounts;
        this.entries = entries;
        this.entityManager = entityManager;
        this.dbTransaction = dbTransaction;
        this.clock = clock;
    }

    @Override
    public GatewayResult debit(OperationReference reference, String userId, Money amount) {
        return once(reference, () -> {
            String currency = amount.currency().getCurrencyCode();
            if (accounts.debit(userId, currency, amount.amount(), now()) == 1) {
                return record(reference, userId, amount, "DEBIT", null, null);
            }
            // No se movió nada: se averigua por qué para anotar el motivo
            String reason = accounts.findById(new AccountEntity.Key(userId, currency))
                    .map(a -> AccountEntity.BLOCKED.equals(a.getStatus()) ? ACCOUNT_BLOCKED : INSUFFICIENT_FUNDS)
                    .orElse(ACCOUNT_NOT_FOUND);
            return record(reference, userId, amount, "DEBIT", reason, null);
        });
    }

    /**
     * Acredita en la cuenta del receptor en esa moneda. No abre cuentas: son solo en ARS y USD, y quien llama ya
     * convirtió el monto a una cuenta que el receptor tiene. Si no es usuario o está bloqueado, se rechaza.
     */
    @Override
    public GatewayResult credit(OperationReference reference, String userId, Money amount) {
        return once(reference, () -> {
            List<AccountEntity> userAccounts = accounts.findByUser(userId);
            if (userAccounts.isEmpty()) {
                return record(reference, userId, amount, "CREDIT", RECIPIENT_NOT_FOUND, null);
            }
            if (userAccounts.stream().anyMatch(a -> AccountEntity.BLOCKED.equals(a.getStatus()))) {
                return record(reference, userId, amount, "CREDIT", RECIPIENT_BLOCKED, null);
            }
            if (accounts.add(userId, amount.currency().getCurrencyCode(), amount.amount(), now()) == 0) {
                return record(reference, userId, amount, "CREDIT", NO_ACCOUNT_IN_CURRENCY, null);
            }
            return record(reference, userId, amount, "CREDIT", null, null);
        });
    }

    /**
     * Devuelve un débito aprobado a la misma cuenta, aunque esté bloqueada: la compensación no debe fallar.
     * El monto y la moneda salen del débito anotado, que es la verdad sobre lo que se sacó.
     */
    @Override
    public GatewayResult refund(OperationReference reference, String debitReference, String userId, Money amount) {
        return once(reference, () -> {
            LedgerEntryEntity debit = entries.findById(debitReference)
                    .filter(entry -> entry.getEntryType().equals("DEBIT") && entry.isApproved())
                    .orElseThrow(() -> new IllegalStateException("No approved debit " + debitReference + " to refund"));
            accounts.add(debit.getUserId(), debit.getCurrency(), debit.getAmount(), now());
            return record(reference, debit.getUserId(), Money.of(debit.getAmount(), debit.getCurrency()), "REFUND",
                    null, debitReference);
        });
    }

    /**
     * Ejecuta la operación una sola vez por referencia. Si dos entregas de la misma operación llegan a la vez,
     * la clave primaria de ledger_entries deja pasar una; la otra se deshace entera y devuelve lo que anotó la primera.
     */
    private GatewayResult once(OperationReference reference, Supplier<GatewayResult> operation) {
        try {
            try {
                return dbTransaction.execute(status -> entries.findById(reference.value()).map(AccountLedger::toResult)
                        .orElseGet(operation));
            } catch (RuntimeException e) {
                if (!violates(e, ENTRY_PRIMARY_KEY)) {
                    throw e;
                }
                return entries.findById(reference.value()).map(AccountLedger::toResult).orElseThrow(() -> e);
            }
        } catch (DataAccessException | TransactionException | PersistenceException e) {
            // TransactionException: ni siquiera se pudo abrir la transacción (la base no responde)
            throw new GatewayUnavailableException("ledger unavailable: " + e.getMessage(), e);
        }
    }

    /** Anota el movimiento. persist + flush: siempre un INSERT, ejecutado ahora para detectar un duplicado acá. */
    private GatewayResult record(OperationReference reference, String userId, Money amount, String type,
                                 String declinedReason, String refundsReference) {
        entityManager.persist(new LedgerEntryEntity(reference.value(), userId, amount.currency().getCurrencyCode(),
                type, amount.amount(), declinedReason, refundsReference, now()));
        entityManager.flush();
        return declinedReason == null ? new GatewayResult.Approved(reference.value())
                : new GatewayResult.Declined(declinedReason);
    }

    private static GatewayResult toResult(LedgerEntryEntity entry) {
        return entry.isApproved() ? new GatewayResult.Approved(entry.getReference())
                : new GatewayResult.Declined(entry.getDetail());
    }

    private static boolean violates(Throwable error, String constraint) {
        for (Throwable t = error; t != null; t = t.getCause()) {
            if (t instanceof ConstraintViolationException cve && constraint.equalsIgnoreCase(cve.getConstraintName())) {
                return true;
            }
        }
        return false;
    }

    private Instant now() {
        return clock.instant();
    }
}
