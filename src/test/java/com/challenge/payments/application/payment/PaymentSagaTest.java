package com.challenge.payments.application.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import com.challenge.payments.domain.event.DomainEvent;
import com.challenge.payments.domain.event.TransactionStatusChanged;
import com.challenge.payments.domain.exception.TransactionNotFoundException;
import com.challenge.payments.domain.model.Money;
import com.challenge.payments.domain.model.P2PDetails;
import com.challenge.payments.domain.model.PageRequest;
import com.challenge.payments.domain.model.PageResult;
import com.challenge.payments.domain.model.StepRecord;
import com.challenge.payments.domain.model.Transaction;
import com.challenge.payments.domain.model.TransactionSearchCriteria;
import com.challenge.payments.domain.model.TransactionStatus;
import com.challenge.payments.domain.model.TransactionType;
import com.challenge.payments.domain.port.GatewayResult;
import com.challenge.payments.domain.port.GatewayUnavailableException;
import com.challenge.payments.domain.port.OutboxRepository;
import com.challenge.payments.domain.port.SagaStepRepository;
import com.challenge.payments.domain.port.TransactionRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * La saga con una receta de prueba de dos pasos: "debit" (se deshace con "refund") y "credit" (el último, sin
 * compensación). Los repositorios son en memoria y cada llamada a un sistema externo se anota, así los tests
 * verifican qué se llamó, en qué orden y con qué referencias.
 */
class PaymentSagaTest {

    private static final Instant AT = Instant.parse("2024-10-15T10:20:00Z");
    private static final Clock CLOCK = Clock.fixed(AT, ZoneOffset.UTC);

    private final InMemoryTransactions transactions = new InMemoryTransactions();
    private final InMemoryJournal journal = new InMemoryJournal();
    private final List<DomainEvent> outbox = new ArrayList<>();
    private final ScriptedGateway gateway = new ScriptedGateway();

    private final PaymentSaga saga = new PaymentSaga(transactions, journal, (OutboxRepository) outbox::add,
            new PaymentProcessors(Arrays.stream(TransactionType.values()).map(this::recipe).toList()),
            new TransactionTemplate(mock(PlatformTransactionManager.class)), CLOCK);

    // ---------- process ----------

    @Test
    void happyPathRunsEveryStepAndCompletes() {
        Transaction tx = given(TransactionStatus.PENDING);

        assertThat(saga.process(tx.id())).isEqualTo(TransactionStatus.COMPLETED);
        assertThat(gateway.calls).containsExactly("debit", "credit");
        assertThat(journal.steps(tx.id())).containsExactly("debit", "credit");
        assertThat(statusEvents()).containsExactly(
                TransactionStatus.PROCESSING, TransactionStatus.COMPLETED);
    }

    @Test
    void declineInTheFirstStepFailsWithoutCompensating() {
        Transaction tx = given(TransactionStatus.PENDING);
        gateway.decline("debit");

        assertThat(saga.process(tx.id())).isEqualTo(TransactionStatus.FAILED);
        assertThat(gateway.calls).containsExactly("debit");
        assertThat(statusEvents()).containsExactly(TransactionStatus.PROCESSING, TransactionStatus.FAILED);
    }

    @Test
    void declineInALaterStepCompensatesWithTheReferenceOfTheUndoneStep() {
        Transaction tx = given(TransactionStatus.PENDING);
        gateway.decline("credit");

        assertThat(saga.process(tx.id())).isEqualTo(TransactionStatus.REVERSED);
        assertThat(gateway.calls).containsExactly("debit", "credit", "refund");
        assertThat(gateway.refundedReference).isEqualTo("ref-debit");
        assertThat(statusEvents()).containsExactly(TransactionStatus.PROCESSING,
                TransactionStatus.COMPENSATING, TransactionStatus.REVERSED);
    }

    @Test
    void declinedCompensationEndsInCompensationFailed() {
        Transaction tx = given(TransactionStatus.PENDING);
        gateway.decline("credit");
        gateway.decline("refund");

        assertThat(saga.process(tx.id())).isEqualTo(TransactionStatus.COMPENSATION_FAILED);
    }

    @Test
    void unavailableSystemStopsTheSagaAndProcessingAgainResumesWithoutRepeatingSteps() {
        Transaction tx = given(TransactionStatus.PENDING);
        gateway.unavailable("credit");

        assertThatThrownBy(() -> saga.process(tx.id())).isInstanceOf(GatewayUnavailableException.class);
        assertThat(transactions.status(tx.id())).isEqualTo(TransactionStatus.PROCESSING);

        gateway.recover("credit");
        assertThat(saga.process(tx.id())).isEqualTo(TransactionStatus.COMPLETED);
        assertThat(gateway.calls).containsExactly("debit", "credit", "credit");
        assertThat(gateway.creditContext).isEqualTo("ref-debit");
    }

    @Test
    void finishedTransactionIsNotProcessedAgain() {
        Transaction tx = given(TransactionStatus.COMPLETED);

        assertThat(saga.process(tx.id())).isEqualTo(TransactionStatus.COMPLETED);
        assertThat(gateway.calls).isEmpty();
        assertThat(outbox).isEmpty();
    }

    @Test
    void unknownTransactionIsRejected() {
        assertThatThrownBy(() -> saga.process("missing")).isInstanceOf(TransactionNotFoundException.class);
    }

    // ---------- giveUp ----------

    @Test
    void givingUpWithNothingDoneFails() {
        Transaction tx = given(TransactionStatus.PENDING);

        assertThat(saga.giveUp(tx.id())).isEqualTo(TransactionStatus.FAILED);
        assertThat(gateway.calls).isEmpty();
        assertThat(statusEvents()).containsExactly(TransactionStatus.PROCESSING, TransactionStatus.FAILED);
    }

    @Test
    void givingUpAfterAnApprovedStepUndoesIt() {
        Transaction tx = given(TransactionStatus.PENDING);
        gateway.unavailable("credit");
        assertThatThrownBy(() -> saga.process(tx.id())).isInstanceOf(GatewayUnavailableException.class);

        assertThat(saga.giveUp(tx.id())).isEqualTo(TransactionStatus.REVERSED);
        assertThat(gateway.calls).containsExactly("debit", "credit", "refund");
        assertThat(gateway.refundedReference).isEqualTo("ref-debit");
    }

    @Test
    void givingUpWhenTheCompensationDoesNotRespondNeedsManualReview() {
        Transaction tx = given(TransactionStatus.PENDING);
        gateway.unavailable("credit");
        gateway.unavailable("refund");
        assertThatThrownBy(() -> saga.process(tx.id())).isInstanceOf(GatewayUnavailableException.class);

        assertThat(saga.giveUp(tx.id())).isEqualTo(TransactionStatus.COMPENSATION_FAILED);
    }

    @Test
    void givingUpOnAFinishedTransactionDoesNothing() {
        Transaction tx = given(TransactionStatus.REVERSED);

        assertThat(saga.giveUp(tx.id())).isEqualTo(TransactionStatus.REVERSED);
        assertThat(gateway.calls).isEmpty();
        assertThat(outbox).isEmpty();
    }

    // ---------- Soporte ----------

    private Transaction given(TransactionStatus status) {
        Transaction tx = Transaction.restore("tx-1", "113411", Money.of(new BigDecimal("50"), "USD"),
                new P2PDetails("113412", null), status, AT, AT, 0L);
        transactions.save(tx);
        return tx;
    }

    private List<TransactionStatus> statusEvents() {
        return outbox.stream().map(e -> ((TransactionStatusChanged) e).newStatus()).toList();
    }

    private PaymentProcessor recipe(TransactionType type) {
        return new PaymentProcessor() {
            @Override
            public TransactionType type() {
                return type;
            }

            @Override
            public List<SagaStep> steps(Transaction transaction) {
                return List.of(
                        SagaStep.compensable("debit", ctx -> gateway.call("debit"), "refund", ctx -> {
                            gateway.refundedReference = ctx.referenceOf("debit");
                            return gateway.call("refund");
                        }),
                        SagaStep.of("credit", ctx -> {
                            gateway.creditContext = ctx.referenceOf("debit");
                            return gateway.call("credit");
                        }));
            }
        };
    }

    /** Responde aprobado con "ref-paso" salvo que el test diga otra cosa; anota cada llamada. */
    private static final class ScriptedGateway {
        final List<String> calls = new ArrayList<>();
        final Map<String, String> behaviour = new HashMap<>();
        String refundedReference;
        String creditContext;

        void decline(String step) {
            behaviour.put(step, "decline");
        }

        void unavailable(String step) {
            behaviour.put(step, "unavailable");
        }

        void recover(String step) {
            behaviour.remove(step);
        }

        GatewayResult call(String step) {
            calls.add(step);
            return switch (behaviour.getOrDefault(step, "approve")) {
                case "decline" -> new GatewayResult.Declined(step + " declined");
                case "unavailable" -> throw new GatewayUnavailableException(step + " unavailable");
                default -> new GatewayResult.Approved("ref-" + step);
            };
        }
    }

    private static final class InMemoryTransactions implements TransactionRepository {
        private final Map<String, Transaction> byId = new HashMap<>();

        @Override
        public Transaction save(Transaction transaction) {
            byId.put(transaction.id(), transaction);
            return transaction;
        }

        @Override
        public Optional<Transaction> findById(String id) {
            return Optional.ofNullable(byId.get(id));
        }

        @Override
        public PageResult<Transaction> search(TransactionSearchCriteria criteria, PageRequest page) {
            throw new UnsupportedOperationException();
        }

        TransactionStatus status(String id) {
            return byId.get(id).status();
        }
    }

    /** Como la tabla real: un paso se anota una sola vez. */
    private static final class InMemoryJournal implements SagaStepRepository {
        private final List<StepRecord> records = new ArrayList<>();

        @Override
        public void save(StepRecord record) {
            boolean repeated = records.stream().anyMatch(r ->
                    r.transactionId().equals(record.transactionId()) && r.step().equals(record.step()));
            if (repeated) {
                throw new IllegalStateException("Step already recorded: " + record.step());
            }
            records.add(record);
        }

        @Override
        public List<StepRecord> findByTransactionId(String transactionId) {
            return records.stream().filter(r -> r.transactionId().equals(transactionId)).toList();
        }

        List<String> steps(String transactionId) {
            return findByTransactionId(transactionId).stream().map(StepRecord::step).toList();
        }
    }
}
