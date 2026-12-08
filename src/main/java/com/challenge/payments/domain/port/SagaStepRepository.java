package com.challenge.payments.domain.port;

import com.challenge.payments.domain.model.StepRecord;
import java.util.List;

/**
 * Puerto de salida: el progreso de la saga de cada transacción, paso por paso.
 * Un paso se anota una sola vez: anotarlo de nuevo es un error (la saga nunca repite un paso anotado).
 */
public interface SagaStepRepository {

    void save(StepRecord record);

    /** Los pasos anotados de una transacción, en el orden en que se anotaron. */
    List<StepRecord> findByTransactionId(String transactionId);
}
