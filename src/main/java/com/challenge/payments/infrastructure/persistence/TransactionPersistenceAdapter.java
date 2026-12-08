package com.challenge.payments.infrastructure.persistence;

import com.challenge.payments.domain.model.PageRequest;
import com.challenge.payments.domain.model.PageResult;
import com.challenge.payments.domain.model.SortDirection;
import com.challenge.payments.domain.model.SortField;
import com.challenge.payments.domain.model.Transaction;
import com.challenge.payments.domain.model.TransactionSearchCriteria;
import com.challenge.payments.domain.port.TransactionRepository;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Repository;

/**
 * Adaptador: implementa el puerto del dominio con JPA y PostgreSQL.
 */
@Repository
class TransactionPersistenceAdapter implements TransactionRepository {

    private final TransactionJpaRepository jpa;
    private final TransactionEntityMapper mapper;

    TransactionPersistenceAdapter(TransactionJpaRepository jpa, TransactionEntityMapper mapper) {
        this.jpa = jpa;
        this.mapper = mapper;
    }

    @Override
    public Transaction save(Transaction transaction) {
        // saveAndFlush: ejecuta el SQL ya, así la versión devuelta es la real (y los errores aparecen acá)
        TransactionEntity saved = jpa.saveAndFlush(mapper.toEntity(transaction));
        return mapper.toDomain(saved);
    }

    @Override
    public Optional<Transaction> findById(String id) {
        return jpa.findById(id).map(mapper::toDomain);
    }

    @Override
    public PageResult<Transaction> search(TransactionSearchCriteria criteria, PageRequest page) {
        Sort.Direction direction = page.direction() == SortDirection.ASC ? Sort.Direction.ASC : Sort.Direction.DESC;
        // El id desempata: con valores repetidos el orden sigue siendo único y la paginación estable
        Sort sort = Sort.by(direction, attribute(page.sortField())).and(Sort.by(direction, "id"));

        Page<TransactionEntity> result = jpa.findAll(TransactionSpecifications.matching(criteria),
                org.springframework.data.domain.PageRequest.of(page.page(), page.size(), sort));

        return new PageResult<>(result.getContent().stream().map(mapper::toDomain).toList(),
                page.page(), page.size(), result.getTotalElements());
    }

    private static String attribute(SortField field) {
        return switch (field) {
            case CREATED_AT -> "createdAt";
            case AMOUNT -> "amount";
            case STATUS -> "status";
        };
    }
}
