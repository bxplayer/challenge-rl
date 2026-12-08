package com.challenge.payments.application.payment;

import com.challenge.payments.domain.event.TransactionStatusChanged;
import com.challenge.payments.domain.exception.TransactionNotFoundException;
import com.challenge.payments.domain.model.StepRecord;
import com.challenge.payments.domain.model.Transaction;
import com.challenge.payments.domain.model.TransactionStatus;
import com.challenge.payments.domain.port.GatewayResult;
import com.challenge.payments.domain.port.GatewayUnavailableException;
import com.challenge.payments.domain.port.OutboxRepository;
import com.challenge.payments.domain.port.SagaStepRepository;
import com.challenge.payments.domain.port.TransactionRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Saga orquestada: ejecuta la receta de un medio de pago paso por paso y, si un paso posterior se rechaza,
 * deshace los anteriores en orden inverso.
 * <p>
 * Cada paso se anota en transaction_steps apenas responde el sistema externo. Si la saga se interrumpe (la app se
 * cae, o un sistema no responde y sale {@code GatewayUnavailableException}), volver a llamar a {@link #process}
 * la retoma: los pasos anotados no se repiten y sus referencias se reutilizan. Llamarla sobre una transacción
 * terminada no hace nada.
 * <p>
 * Las llamadas a los sistemas externos van fuera de las transacciones de la base: una red lenta no deja una
 * conexión tomada. Cada cambio de estado se guarda junto con su evento en el outbox, en una sola transacción.
 */
@Service
public class PaymentSaga {

    private static final Logger log = LoggerFactory.getLogger(PaymentSaga.class);

    private final TransactionRepository transactions;
    private final SagaStepRepository journal;
    private final OutboxRepository outbox;
    private final PaymentProcessors processors;
    private final TransactionTemplate dbTransaction;
    private final Clock clock;

    public PaymentSaga(TransactionRepository transactions, SagaStepRepository journal, OutboxRepository outbox,
                       PaymentProcessors processors, TransactionTemplate dbTransaction, Clock clock) {
        this.transactions = transactions;
        this.journal = journal;
        this.outbox = outbox;
        this.processors = processors;
        this.dbTransaction = dbTransaction;
        this.clock = clock;
    }

    /** Procesa (o retoma) la transacción y devuelve el estado en que quedó. */
    public TransactionStatus process(String transactionId) {
        Run run = start(transactionId);
        Transaction tx = run.tx();
        if (tx.status() == TransactionStatus.PROCESSING) {
            tx = runForward(tx, run.steps(), run.done());
        }
        if (tx.status() == TransactionStatus.COMPENSATING) {
            tx = compensate(tx, run.steps(), run.done());
        }
        return tx.status();
    }

    /**
     * Se da por vencida con una transacción que no pudo avanzar después de todos los reintentos (un sistema externo
     * no respondió). No la deja colgada: deshace lo que ya se hizo y termina en REVERSED, o en FAILED si no había
     * nada hecho. Si tampoco se puede deshacer, termina en COMPENSATION_FAILED para revisión manual.
     */
    public TransactionStatus giveUp(String transactionId) {
        Run run = start(transactionId);
        Transaction tx = run.tx();
        if (tx.status().isFinal()) {
            return tx.status();
        }
        log.warn("Transaction {}: giving up after retries in {}", transactionId, tx.status());
        if (tx.status() == TransactionStatus.PROCESSING) {
            tx = stopForward(tx, run.steps(), run.done());
        }
        if (tx.status() == TransactionStatus.COMPENSATING) {
            try {
                tx = compensate(tx, run.steps(), run.done());
            } catch (GatewayUnavailableException e) {
                log.error("Transaction {}: compensation could not be completed ({}); manual review required",
                        transactionId, e.getMessage());
                tx = changeStatus(tx, Transaction::markCompensationFailed);
            }
        }
        return tx.status();
    }

    /**
     * Carga la transacción, su receta y los pasos ya anotados, y la pasa de PENDING a PROCESSING.
     * Si la transacción ya terminó, la devuelve tal cual: no hay nada que hacer.
     */
    private Run start(String transactionId) {
        Transaction tx = transactions.findById(transactionId)
                .orElseThrow(() -> new TransactionNotFoundException(transactionId));
        if (tx.status().isFinal()) {
            log.debug("Transaction {} already finished as {}: nothing to do", transactionId, tx.status());
            return new Run(tx, List.of(), Map.of());
        }
        List<SagaStep> steps = processors.forType(tx.type()).steps(tx);
        Map<String, StepRecord> done = new HashMap<>();
        journal.findByTransactionId(transactionId).forEach(r -> done.put(r.step(), r));
        if (tx.status() == TransactionStatus.PENDING) {
            tx = changeStatus(tx, Transaction::markProcessing);
        }
        return new Run(tx, steps, done);
    }

    /** Lo que necesita la saga para avanzar o rendirse: la transacción, su receta y los pasos anotados. */
    private record Run(Transaction tx, List<SagaStep> steps, Map<String, StepRecord> done) {}

    /** Ejecuta los pasos en orden. Termina en COMPLETED, FAILED (nada que deshacer) o COMPENSATING. */
    private Transaction runForward(Transaction tx, List<SagaStep> steps, Map<String, StepRecord> done) {
        for (SagaStep step : steps) {
            StepRecord record = done.get(step.name());
            if (record == null) {
                record = execute(tx, step.name(), step.action(), done);
            }
            if (!record.approved()) {
                log.info("Transaction {}: step '{}' declined ({})", tx.id(), step.name(), record.detail());
                return stopForward(tx, steps, done);
            }
        }
        return changeStatus(tx, Transaction::markCompleted);
    }

    /**
     * Deja de avanzar: si algún paso con compensación quedó aprobado, hay algo que deshacer (COMPENSATING);
     * si no, el pago falla sin más (FAILED). Es la única regla para decidirlo, la use process o giveUp.
     */
    private Transaction stopForward(Transaction tx, List<SagaStep> steps, Map<String, StepRecord> done) {
        boolean somethingToUndo = steps.stream().anyMatch(s -> s.compensationIfAny().isPresent()
                && done.containsKey(s.name()) && done.get(s.name()).approved());
        log.info("Transaction {}: {}", tx.id(), somethingToUndo ? "compensating" : "nothing to undo");
        return changeStatus(tx, somethingToUndo ? Transaction::markCompensating : Transaction::markFailed);
    }

    /** Deshace en orden inverso los pasos aprobados que tienen compensación. Termina en REVERSED o COMPENSATION_FAILED. */
    private Transaction compensate(Transaction tx, List<SagaStep> steps, Map<String, StepRecord> done) {
        for (int i = steps.size() - 1; i >= 0; i--) {
            SagaStep step = steps.get(i);
            StepRecord original = done.get(step.name());
            if (original == null || !original.approved() || step.compensationIfAny().isEmpty()) {
                continue;
            }
            SagaStep.Compensation compensation = step.compensation();
            StepRecord record = done.get(compensation.name());
            if (record == null) {
                record = execute(tx, compensation.name(), compensation.action(), done);
            }
            if (!record.approved()) {
                // Reintentar un rechazo no sirve: queda para revisión manual
                log.error("Transaction {}: compensation '{}' of step '{}' declined ({}); manual review required",
                        tx.id(), compensation.name(), step.name(), record.detail());
                return changeStatus(tx, Transaction::markCompensationFailed);
            }
        }
        return changeStatus(tx, Transaction::markReversed);
    }

    /** Llama al sistema externo (fuera de toda transacción de la base) y anota el resultado. */
    private StepRecord execute(Transaction tx, String stepName, StepAction action, Map<String, StepRecord> done) {
        StepContext context = StepContext.of(tx, approvedReferences(done));
        GatewayResult result = action.execute(context);

        Instant now = clock.instant();
        StepRecord record;
        if (result instanceof GatewayResult.Approved approved) {
            record = StepRecord.approved(tx.id(), stepName, approved.reference(), now);
        } else {
            record = StepRecord.declined(tx.id(), stepName, ((GatewayResult.Declined) result).reason(), now);
        }
        dbTransaction.executeWithoutResult(status -> journal.save(record));
        done.put(stepName, record);
        return record;
    }

    private static Map<String, String> approvedReferences(Map<String, StepRecord> done) {
        Map<String, String> references = new HashMap<>();
        done.values().forEach(r -> r.reference().ifPresent(ref -> references.put(r.step(), ref)));
        return references;
    }

    /** Cambia el estado y escribe el evento en el outbox, en una sola transacción. */
    private Transaction changeStatus(Transaction tx, BiConsumer<Transaction, Clock> transition) {
        return dbTransaction.execute(status -> {
            TransactionStatus previous = tx.status();
            transition.accept(tx, clock);
            Transaction saved = transactions.save(tx);
            outbox.append(TransactionStatusChanged.of(saved, previous));
            log.info("Transaction {}: {} -> {}", saved.id(), previous, saved.status());
            return saved;
        });
    }
}
