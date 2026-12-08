package com.challenge.payments.domain.model;

import com.challenge.payments.domain.exception.DomainValidationException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Currency;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Filtros del historial de un usuario. Solo userId es obligatorio; el resto es opcional
 * (un conjunto vacío o un valor null significan "sin filtrar por eso").
 * <p>
 * El historial incluye las transacciones donde el usuario es dueño y los P2P donde es el receptor.
 */
public record TransactionSearchCriteria(
        String userId,
        Set<TransactionType> types,
        Set<TransactionStatus> statuses,
        Set<Currency> currencies,
        Instant from,
        Instant to,
        BigDecimal minAmount,
        BigDecimal maxAmount,
        String text) {

    public static final int MAX_TEXT_LENGTH = 100;

    public TransactionSearchCriteria {
        Require.notBlank(userId, "user_id");
        types = types == null ? Set.of() : Set.copyOf(types);
        statuses = statuses == null ? Set.of() : Set.copyOf(statuses);
        currencies = currencies == null ? Set.of() : Set.copyOf(currencies);

        if (from != null && to != null) {
            Require.isTrue(!from.isAfter(to), "from must not be after to");
        }
        if (minAmount != null) {
            Require.isTrue(minAmount.signum() >= 0, "min_amount must be 0 or greater");
        }
        if (maxAmount != null) {
            Require.isTrue(maxAmount.signum() >= 0, "max_amount must be 0 or greater");
        }
        if (minAmount != null && maxAmount != null) {
            Require.isTrue(minAmount.compareTo(maxAmount) <= 0, "min_amount must not be greater than max_amount");
        }

        // Texto vacío equivale a no buscar; se recorta para no buscar espacios por error
        text = text == null || text.isBlank() ? null : text.strip();
        if (text != null) {
            Require.isTrue(text.length() <= MAX_TEXT_LENGTH, "q must have at most " + MAX_TEXT_LENGTH + " characters");
        }
    }

    /** Solo el usuario, sin filtros. */
    public static TransactionSearchCriteria forUser(String userId) {
        return new TransactionSearchCriteria(userId, null, null, null, null, null, null, null, null);
    }

    /** Convierte códigos ISO 4217 ("USD", "EUR") en monedas, rechazando los inexistentes. */
    public static Set<Currency> currencies(Set<String> codes) {
        if (codes == null) {
            return Set.of();
        }
        return codes.stream().map(code -> {
            try {
                return Currency.getInstance(code);
            } catch (IllegalArgumentException | NullPointerException e) {
                throw new DomainValidationException("invalid ISO 4217 currency: " + code);
            }
        }).collect(Collectors.toUnmodifiableSet());
    }

    public Optional<String> searchText() {
        return Optional.ofNullable(text);
    }
}
