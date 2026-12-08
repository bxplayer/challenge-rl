package com.challenge.payments.domain.model;

import java.util.List;
import java.util.function.Function;

/** Una página de resultados y el total, para que el cliente sepa cuántas páginas hay. */
public record PageResult<T>(List<T> content, int page, int size, long totalElements) {

    public PageResult {
        content = List.copyOf(Require.notNull(content, "content"));
        Require.isTrue(page >= 0, "page must be 0 or greater");
        Require.isTrue(size >= 1, "size must be 1 or greater");
        Require.isTrue(totalElements >= 0, "totalElements must be 0 or greater");
    }

    public long totalPages() {
        return (totalElements + size - 1) / size;
    }

    /** Misma página con el contenido transformado (por ejemplo, de Transaction a su respuesta JSON). */
    public <R> PageResult<R> map(Function<T, R> mapper) {
        return new PageResult<>(content.stream().map(mapper).toList(), page, size, totalElements);
    }
}
