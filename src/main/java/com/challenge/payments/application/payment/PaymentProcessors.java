package com.challenge.payments.application.payment;

import com.challenge.payments.domain.model.TransactionType;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Registro de estrategias: exactamente una por tipo de transacción. Se valida al arrancar: si alguien agrega un
 * tipo y se olvida su estrategia, la app no arranca (mejor fallar al desplegar que con el primer pago de ese tipo).
 */
@Component
public class PaymentProcessors {

    private final Map<TransactionType, PaymentProcessor> byType = new EnumMap<>(TransactionType.class);

    public PaymentProcessors(List<PaymentProcessor> processors) {
        for (PaymentProcessor processor : processors) {
            PaymentProcessor previous = byType.put(processor.type(), processor);
            if (previous != null) {
                throw new IllegalStateException("Two payment processors for %s: %s and %s".formatted(
                        processor.type(), previous.getClass().getSimpleName(), processor.getClass().getSimpleName()));
            }
        }
        for (TransactionType type : TransactionType.values()) {
            if (!byType.containsKey(type)) {
                throw new IllegalStateException("No payment processor for " + type);
            }
        }
    }

    public PaymentProcessor forType(TransactionType type) {
        return byType.get(type);
    }
}
