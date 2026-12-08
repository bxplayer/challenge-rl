package com.challenge.payments.application.usecase;

import com.challenge.payments.application.fx.ExchangeRates;
import com.challenge.payments.domain.event.TransactionCreated;
import com.challenge.payments.domain.exception.IdempotencyKeyConflictException;
import com.challenge.payments.domain.model.Account;
import com.challenge.payments.domain.model.CardDetails;
import com.challenge.payments.domain.model.FxQuote;
import com.challenge.payments.domain.model.IdempotencyRecord;
import com.challenge.payments.domain.model.Transaction;
import com.challenge.payments.domain.port.AccountRepository;
import com.challenge.payments.domain.port.DuplicateIdempotencyKeyException;
import com.challenge.payments.domain.port.IdempotencyCache;
import com.challenge.payments.domain.port.IdempotencyRepository;
import com.challenge.payments.domain.port.OutboxRepository;
import com.challenge.payments.domain.port.TransactionRepository;
import java.time.Clock;
import java.util.Currency;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Crea una transacción de forma idempotente: el pago, su Idempotency-Key y el evento del outbox
 * se guardan en una sola transacción de base de datos.
 * <p>
 * Redis es un atajo delante de la base: responde los reintentos de keys ya terminadas sin abrir una transacción.
 * Si Redis no responde, el flujo sigue igual contra PostgreSQL, que es la garantía.
 */
@Service
public class CreateTransactionUseCase {

    private final TransactionRepository transactions;
    private final IdempotencyRepository idempotency;
    private final OutboxRepository outbox;
    private final IdempotencyCache cache;
    private final AccountRepository accounts;
    private final ExchangeRates exchangeRates;
    private final TransactionTemplate dbTransaction;
    private final Clock clock;

    public CreateTransactionUseCase(TransactionRepository transactions, IdempotencyRepository idempotency,
                                    OutboxRepository outbox, IdempotencyCache cache, AccountRepository accounts,
                                    ExchangeRates exchangeRates, TransactionTemplate dbTransaction, Clock clock) {
        this.transactions = transactions;
        this.idempotency = idempotency;
        this.outbox = outbox;
        this.cache = cache;
        this.accounts = accounts;
        this.exchangeRates = exchangeRates;
        this.dbTransaction = dbTransaction;
        this.clock = clock;
    }

    public CreateTransactionResult execute(CreateTransactionCommand command, String idempotencyKey) {
        String userId = command.userId();
        String requestHash = RequestFingerprint.of(command);

        // 1. ¿La key ya terminó? Se responde sin abrir una transacción
        Optional<CreateTransactionResult> cached = replayFromCache(userId, idempotencyKey, requestHash);
        if (cached.isPresent()) {
            return cached.get();
        }

        // 2. La base de datos: la fuente de verdad. Si dos requests con la misma key llegan a la vez, la clave
        // primaria de idempotency_keys deja pasar uno y el otro devuelve la transacción del ganador
        CreateTransactionResult result = executeInDatabase(command, idempotencyKey, requestHash);

        // 3. Los reintentos siguientes se responden desde el caché
        cache.complete(userId, idempotencyKey, requestHash, result.transaction().id());
        return result;
    }

    private Optional<CreateTransactionResult> replayFromCache(String userId, String idempotencyKey,
                                                              String requestHash) {
        return cache.lookup(userId, idempotencyKey).flatMap(done -> {
            if (!done.requestHash().equals(requestHash)) {
                throw new IdempotencyKeyConflictException(idempotencyKey);
            }
            return transactions.findById(done.transactionId())
                    .map(original -> new CreateTransactionResult(original, true));
        });
    }

    private CreateTransactionResult executeInDatabase(CreateTransactionCommand command, String idempotencyKey,
                                                      String requestHash) {
        try {
            return dbTransaction.execute(status -> createOrReplay(command, idempotencyKey, requestHash));
        } catch (DuplicateIdempotencyKeyException raceLost) {
            // Otro request con la misma key confirmó primero: nuestra transacción ya se deshizo entera.
            // En una transacción nueva leemos la del ganador y la devolvemos.
            return dbTransaction.execute(status -> idempotency.find(command.userId(), idempotencyKey)
                    .map(existing -> replay(existing, idempotencyKey, requestHash))
                    .orElseThrow(() -> raceLost));
        }
    }

    private CreateTransactionResult createOrReplay(CreateTransactionCommand command, String idempotencyKey,
                                                   String requestHash) {
        var existing = idempotency.find(command.userId(), idempotencyKey);
        if (existing.isPresent()) {
            return replay(existing.get(), idempotencyKey, requestHash);
        }

        // Se cotiza recién acá, después de descartar un reintento: un reintento devuelve la cotización original
        // aunque la tasa haya cambiado desde entonces
        FxQuote fx = quoteIfNeeded(command).orElse(null);
        Transaction created = transactions.save(
                Transaction.create(command.userId(), command.amount(), command.details(), fx, clock));
        // Si dos requests llegan a la vez, Postgres frena este INSERT hasta que el otro confirme y lo rechaza
        idempotency.save(new IdempotencyRecord(command.userId(), idempotencyKey, requestHash, created.id(),
                created.createdAt()));
        outbox.append(TransactionCreated.of(created));
        return new CreateTransactionResult(created, false);
    }

    private CreateTransactionResult replay(IdempotencyRecord existing, String idempotencyKey, String requestHash) {
        if (!existing.matches(requestHash)) {
            throw new IdempotencyKeyConflictException(idempotencyKey);
        }
        Transaction original = transactions.findById(existing.transactionId())
                .orElseThrow(() -> new IllegalStateException(
                        "Idempotency-Key points to missing transaction " + existing.transactionId()));
        return new CreateTransactionResult(original, true);
    }

    /**
     * Transferencia y P2P se cobran de una cuenta del usuario:
     * <ul>
     *   <li>si tiene cuenta en la moneda del pago, sale de ahí y no hay conversión;</li>
     *   <li>si no, sale de su cuenta principal, convertido con una cotización que queda congelada;</li>
     *   <li>si no tiene cuentas, no se convierte (el débito se rechazará al procesar el pago).</li>
     * </ul>
     * La tarjeta nunca se convierte: la plata está en el banco emisor y convierte la red de tarjetas.
     */
    private Optional<FxQuote> quoteIfNeeded(CreateTransactionCommand command) {
        if (command.details() instanceof CardDetails) {
            return Optional.empty();
        }
        List<Account> owned = accounts.findByUser(command.userId());
        Currency paymentCurrency = command.amount().currency();
        if (owned.stream().anyMatch(account -> account.currency().equals(paymentCurrency))) {
            return Optional.empty();
        }
        return owned.stream().filter(Account::primary).findFirst()
                .map(primary -> exchangeRates.quote(command.amount(), primary.currency()));
    }
}
