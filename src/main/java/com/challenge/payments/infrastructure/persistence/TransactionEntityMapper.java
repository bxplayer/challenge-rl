package com.challenge.payments.infrastructure.persistence;

import com.challenge.payments.domain.model.BankTransferDetails;
import com.challenge.payments.domain.model.CardDetails;
import com.challenge.payments.domain.model.FxQuote;
import com.challenge.payments.domain.model.Merchant;
import com.challenge.payments.domain.model.Money;
import com.challenge.payments.domain.model.P2PDetails;
import com.challenge.payments.domain.model.Transaction;
import com.challenge.payments.domain.model.TransactionDetails;
import com.challenge.payments.domain.model.TransactionType;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Traduce entre el dominio y la entidad JPA. Los detalles de cada tipo se guardan como JSON
 * con un formato propio de la persistencia, independiente de los nombres de las clases del dominio.
 */
@Component
class TransactionEntityMapper {

    // Mapper propio: el formato guardado no debe cambiar si cambia la configuración de Jackson de la API
    private final JsonMapper json = JsonMapper.builder().build();

    TransactionEntity toEntity(Transaction tx) {
        FxQuote fx = tx.fx().orElse(null);
        return new TransactionEntity(
                tx.id(),
                tx.type(),
                tx.userId(),
                tx.counterpartyId().orElse(null),
                tx.amount().amount(),
                tx.amount().currency().getCurrencyCode(),
                tx.status(),
                json.writeValueAsString(toJson(tx.details())),
                fx == null ? null : fx.charged().amount(),
                fx == null ? null : fx.charged().currency().getCurrencyCode(),
                fx == null ? null : fx.rate(),
                fx == null ? null : fx.ratePublishedAt(),
                tx.createdAt(),
                tx.updatedAt(),
                tx.version().orElse(null));
    }

    Transaction toDomain(TransactionEntity entity) {
        Money amount = Money.of(entity.getAmount(), entity.getCurrency());
        FxQuote fx = entity.getFxChargedAmount() == null ? null
                : new FxQuote(amount, Money.of(entity.getFxChargedAmount(), entity.getFxChargedCurrency()),
                        entity.getFxRate(), entity.getFxRatePublishedAt());
        return Transaction.restore(
                entity.getId(),
                entity.getUserId(),
                amount,
                fromJson(entity.getType(), entity.getDetails()),
                fx,
                entity.getStatus(),
                entity.getCreatedAt(),
                entity.getUpdatedAt(),
                entity.getVersion());
    }

    private Object toJson(TransactionDetails details) {
        if (details instanceof CardDetails card) {
            return new CardJson(card.cardId(),
                    new MerchantJson(card.merchant().name(), card.merchant().merchantId()), card.mccCode());
        }
        if (details instanceof BankTransferDetails bank) {
            return new BankTransferJson(bank.bankCode(), bank.recipientAccount());
        }
        if (details instanceof P2PDetails p2p) {
            return new P2PJson(p2p.recipientId(), p2p.note());
        }
        throw new IllegalStateException("Unknown details type: " + details.getClass());
    }

    private TransactionDetails fromJson(TransactionType type, String value) {
        return switch (type) {
            case CARD -> {
                CardJson card = json.readValue(value, CardJson.class);
                yield new CardDetails(card.cardId(),
                        new Merchant(card.merchant().name(), card.merchant().merchantId()), card.mccCode());
            }
            case BANK_TRANSFER -> {
                BankTransferJson bank = json.readValue(value, BankTransferJson.class);
                yield new BankTransferDetails(bank.bankCode(), bank.recipientAccount());
            }
            case P2P -> {
                P2PJson p2p = json.readValue(value, P2PJson.class);
                yield new P2PDetails(p2p.recipientId(), p2p.note());
            }
        };
    }

    // Formato del JSON guardado en la columna details (snake_case, igual que la API)

    record CardJson(@JsonProperty("card_id") String cardId,
                    @JsonProperty("merchant") MerchantJson merchant,
                    @JsonProperty("mcc_code") int mccCode) {
    }

    record MerchantJson(@JsonProperty("name") String name,
                        @JsonProperty("merchant_id") String merchantId) {
    }

    record BankTransferJson(@JsonProperty("bank_code") String bankCode,
                            @JsonProperty("recipient_account") String recipientAccount) {
    }

    record P2PJson(@JsonProperty("recipient_id") String recipientId,
                   @JsonProperty("note") String note) {
    }
}
