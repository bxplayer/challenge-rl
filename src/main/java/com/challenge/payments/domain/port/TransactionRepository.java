package com.challenge.payments.domain.port;

import com.challenge.payments.domain.model.PageRequest;
import com.challenge.payments.domain.model.PageResult;
import com.challenge.payments.domain.model.Transaction;
import com.challenge.payments.domain.model.TransactionSearchCriteria;
import java.util.Optional;

/**
 * Puerto de salida: cómo el dominio guarda y lee transacciones, sin saber qué base de datos hay detrás.
 */
public interface TransactionRepository {

    /** Guarda la transacción y la devuelve con su versión actualizada. */
    Transaction save(Transaction transaction);

    Optional<Transaction> findById(String id);

    /** Historial de un usuario: sus transacciones y los P2P que recibió, filtrado, ordenado y paginado. */
    PageResult<Transaction> search(TransactionSearchCriteria criteria, PageRequest page);
}
