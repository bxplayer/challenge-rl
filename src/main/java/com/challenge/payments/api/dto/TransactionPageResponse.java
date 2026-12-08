package com.challenge.payments.api.dto;

import java.util.List;

/** Una página del historial. Cada elemento tiene el formato de su tipo, como en el enunciado. */
public record TransactionPageResponse(
        List<TransactionResponse> content,
        int page,
        int size,
        long totalElements,
        long totalPages) {
}
