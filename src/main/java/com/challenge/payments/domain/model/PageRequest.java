package com.challenge.payments.domain.model;

/**
 * Qué página pedir y cómo ordenarla. Tipo propio del dominio: el puerto no depende de Pageable de Spring.
 */
public record PageRequest(int page, int size, SortField sortField, SortDirection direction) {

    public static final int DEFAULT_SIZE = 20;
    public static final int MAX_SIZE = 100;

    public PageRequest {
        Require.isTrue(page >= 0, "page must be 0 or greater");
        Require.isTrue(size >= 1 && size <= MAX_SIZE, "size must be between 1 and " + MAX_SIZE);
        Require.notNull(sortField, "sort field");
        Require.notNull(direction, "sort direction");
    }

    /** Primera página, más recientes primero: el orden natural de un historial. */
    public static PageRequest firstPage() {
        return new PageRequest(0, DEFAULT_SIZE, SortField.CREATED_AT, SortDirection.DESC);
    }

    /** Cuántos elementos saltear. long: page * size podría no entrar en un int. */
    public long offset() {
        return (long) page * size;
    }
}
