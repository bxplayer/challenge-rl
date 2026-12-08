package com.challenge.payments.application.payment;

import java.util.Objects;
import java.util.Optional;

/**
 * Un paso de la receta de un medio de pago: su acción y, si deja algo hecho que haya que deshacer cuando
 * un paso posterior falla, su compensación.
 */
public record SagaStep(String name, StepAction action, Compensation compensation) {

    public SagaStep {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(action, "action");
    }

    /** Un paso sin nada que deshacer (por ejemplo, el último). */
    public static SagaStep of(String name, StepAction action) {
        return new SagaStep(name, action, null);
    }

    /** Un paso que, si se aprobó y después algo falla, se deshace con la compensación. */
    public static SagaStep compensable(String name, StepAction action, String compensationName,
                                       StepAction compensationAction) {
        return new SagaStep(name, action, new Compensation(compensationName, compensationAction));
    }

    public Optional<Compensation> compensationIfAny() {
        return Optional.ofNullable(compensation);
    }

    /** @param name nombre propio de la compensación (por ejemplo "void" o "refund"), registrado como un paso más */
    public record Compensation(String name, StepAction action) {
        public Compensation {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(action, "action");
        }
    }
}
