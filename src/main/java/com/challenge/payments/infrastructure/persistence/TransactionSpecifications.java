package com.challenge.payments.infrastructure.persistence;

import com.challenge.payments.domain.model.TransactionSearchCriteria;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Currency;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import org.springframework.data.jpa.domain.Specification;

/**
 * Arma la consulta del historial pieza por pieza: cada filtro presente suma una condición AND,
 * los ausentes no aparecen en el SQL.
 */
final class TransactionSpecifications {

    private static final char LIKE_ESCAPE = '\\';

    private TransactionSpecifications() {
    }

    static Specification<TransactionEntity> matching(TransactionSearchCriteria criteria) {
        List<Specification<TransactionEntity>> filters = new ArrayList<>();
        filters.add(belongsTo(criteria.userId()));
        if (!criteria.types().isEmpty()) {
            filters.add(in("type", criteria.types()));
        }
        if (!criteria.statuses().isEmpty()) {
            filters.add(in("status", criteria.statuses()));
        }
        if (!criteria.currencies().isEmpty()) {
            filters.add(in("currency", criteria.currencies().stream()
                    .map(Currency::getCurrencyCode).collect(Collectors.toSet())));
        }
        if (criteria.from() != null) {
            filters.add(createdFrom(criteria.from()));
        }
        if (criteria.to() != null) {
            filters.add(createdTo(criteria.to()));
        }
        if (criteria.minAmount() != null) {
            filters.add(amountAtLeast(criteria.minAmount()));
        }
        if (criteria.maxAmount() != null) {
            filters.add(amountAtMost(criteria.maxAmount()));
        }
        criteria.searchText().ifPresent(text -> filters.add(matchesText(text)));

        return filters.stream().reduce(Specification::and).orElseThrow();
    }

    /** Dueño de la transacción, o receptor de un P2P: así el P2P aparece en los dos historiales. */
    static Specification<TransactionEntity> belongsTo(String userId) {
        return (root, query, cb) -> cb.or(
                cb.equal(root.get("userId"), userId),
                cb.equal(root.get("counterpartyId"), userId));
    }

    static Specification<TransactionEntity> in(String attribute, Collection<?> values) {
        return (root, query, cb) -> root.get(attribute).in(values);
    }

    static Specification<TransactionEntity> createdFrom(Instant from) {
        return (root, query, cb) -> cb.greaterThanOrEqualTo(root.get("createdAt"), from);
    }

    static Specification<TransactionEntity> createdTo(Instant to) {
        return (root, query, cb) -> cb.lessThanOrEqualTo(root.get("createdAt"), to);
    }

    static Specification<TransactionEntity> amountAtLeast(BigDecimal min) {
        return (root, query, cb) -> cb.greaterThanOrEqualTo(root.get("amount"), min);
    }

    static Specification<TransactionEntity> amountAtMost(BigDecimal max) {
        return (root, query, cb) -> cb.lessThanOrEqualTo(root.get("amount"), max);
    }

    /**
     * Busca el texto, sin distinguir mayúsculas, en los campos que escribe una persona:
     * nota del P2P, nombre del comercio, banco y cuenta destino (dentro del JSONB details).
     */
    static Specification<TransactionEntity> matchesText(String text) {
        String pattern = "%" + escapeLike(text.toLowerCase(Locale.ROOT)) + "%";
        return (root, query, cb) -> cb.or(
                contains(cb, jsonText(cb, root, "note"), pattern),
                contains(cb, jsonText(cb, root, "merchant", "name"), pattern),
                contains(cb, jsonText(cb, root, "bank_code"), pattern),
                contains(cb, jsonText(cb, root, "recipient_account"), pattern));
    }

    /** details -> 'a' -> 'b' como texto: jsonb_extract_path_text(details, 'a', 'b'). */
    private static Expression<String> jsonText(CriteriaBuilder cb, Root<TransactionEntity> root, String... path) {
        List<Expression<?>> args = new ArrayList<>();
        args.add(root.get("details"));
        for (String key : path) {
            args.add(cb.literal(key));
        }
        return cb.function("jsonb_extract_path_text", String.class, args.toArray(Expression[]::new));
    }

    private static Predicate contains(CriteriaBuilder cb, Expression<String> value, String pattern) {
        return cb.like(cb.lower(value), pattern, LIKE_ESCAPE);
    }

    /** % y _ son comodines en LIKE: se escapan para buscar el texto literal ("100%" busca "100%"). */
    static String escapeLike(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
