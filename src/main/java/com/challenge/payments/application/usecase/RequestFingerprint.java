package com.challenge.payments.application.usecase;

import com.challenge.payments.domain.model.BankTransferDetails;
import com.challenge.payments.domain.model.CardDetails;
import com.challenge.payments.domain.model.P2PDetails;
import com.challenge.payments.domain.model.TransactionDetails;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;

/**
 * Huella SHA-256 de un pedido. Se calcula sobre el comando (ya parseado y normalizado), no sobre el
 * texto del JSON: el orden de los campos, los espacios o escribir 100 en vez de 100.00 no la cambian.
 */
final class RequestFingerprint {

    // Separador que no aparece en datos normales, para que "ab"+"c" no se confunda con "a"+"bc"
    private static final String SEPARATOR = "\u001F";

    private RequestFingerprint() {
    }

    static String of(CreateTransactionCommand command) {
        List<String> parts = new ArrayList<>(List.of(
                command.details().type().name(),
                command.userId(),
                command.amount().amount().toPlainString(),
                command.amount().currency().getCurrencyCode()));
        parts.addAll(detailParts(command.details()));
        return sha256(String.join(SEPARATOR, parts));
    }

    private static List<String> detailParts(TransactionDetails details) {
        if (details instanceof CardDetails card) {
            return List.of(card.cardId(), card.merchant().name(), card.merchant().merchantId(),
                    String.valueOf(card.mccCode()));
        }
        if (details instanceof BankTransferDetails bank) {
            return List.of(bank.bankCode(), bank.recipientAccount());
        }
        if (details instanceof P2PDetails p2p) {
            return List.of(p2p.recipientId(), Objects.requireNonNullElse(p2p.note(), ""));
        }
        throw new IllegalStateException("Unknown details type: " + details.getClass());
    }

    private static String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            // Toda JVM está obligada a soportar SHA-256
            throw new IllegalStateException(e);
        }
    }
}
