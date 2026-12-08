package com.challenge.payments.api.mapper;

import com.challenge.payments.api.dto.BankTransferRequest;
import com.challenge.payments.api.dto.BankTransferResponse;
import com.challenge.payments.api.dto.CardPaymentRequest;
import com.challenge.payments.api.dto.CardPaymentResponse;
import com.challenge.payments.api.dto.CreateTransactionRequest;
import com.challenge.payments.api.dto.FxDto;
import com.challenge.payments.api.dto.MerchantDto;
import com.challenge.payments.api.dto.P2PTransferRequest;
import com.challenge.payments.api.dto.P2PTransferResponse;
import com.challenge.payments.api.dto.TransactionResponse;
import com.challenge.payments.application.usecase.CreateTransactionCommand;
import com.challenge.payments.domain.model.BankTransferDetails;
import com.challenge.payments.domain.model.CardDetails;
import com.challenge.payments.domain.model.FxQuote;
import com.challenge.payments.domain.model.Merchant;
import com.challenge.payments.domain.model.Money;
import com.challenge.payments.domain.model.P2PDetails;
import com.challenge.payments.domain.model.Transaction;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.springframework.stereotype.Component;

/**
 * Traduce entre el contrato de la API (formato del enunciado) y el modelo del dominio.
 */
@Component
public class TransactionApiMapper {

    public CreateTransactionCommand toCommand(CreateTransactionRequest request) {
        Money amount = Money.of(request.amount(), request.currency());
        if (request instanceof CardPaymentRequest card) {
            Merchant merchant = new Merchant(card.merchant().name(), card.merchant().merchantId());
            return new CreateTransactionCommand(card.userId(), amount,
                    new CardDetails(card.cardId(), merchant, card.mccCode()));
        }
        if (request instanceof BankTransferRequest bank) {
            return new CreateTransactionCommand(bank.userId(), amount,
                    new BankTransferDetails(bank.bankCode(), bank.recipientAccount()));
        }
        if (request instanceof P2PTransferRequest p2p) {
            return new CreateTransactionCommand(p2p.senderId(), amount,
                    new P2PDetails(p2p.recipientId(), p2p.note()));
        }
        throw new IllegalStateException("Unknown request type: " + request.getClass());
    }

    public TransactionResponse toResponse(Transaction tx) {
        BigDecimal amount = plain(tx.amount().amount());
        String currency = tx.amount().currency().getCurrencyCode();
        Instant createdAt = tx.createdAt().truncatedTo(ChronoUnit.SECONDS);
        FxDto fx = tx.fx().map(TransactionApiMapper::toFx).orElse(null);

        if (tx.details() instanceof CardDetails card) {
            return new CardPaymentResponse(tx.type(), tx.id(), card.cardId(), tx.userId(), amount, currency,
                    tx.status(), createdAt,
                    new MerchantDto(card.merchant().name(), card.merchant().merchantId()), card.mccCode());
        }
        if (tx.details() instanceof BankTransferDetails bank) {
            return new BankTransferResponse(tx.type(), tx.id(), tx.userId(), amount, currency,
                    tx.status(), createdAt, bank.bankCode(), bank.recipientAccount(), fx);
        }
        if (tx.details() instanceof P2PDetails p2p) {
            return new P2PTransferResponse(tx.type(), tx.id(), tx.userId(), p2p.recipientId(), amount, currency,
                    tx.status(), createdAt, p2p.note(), fx);
        }
        throw new IllegalStateException("Unknown details type: " + tx.details().getClass());
    }

    private static FxDto toFx(FxQuote fx) {
        return new FxDto(plain(fx.charged().amount()), fx.charged().currency().getCurrencyCode(), plain(fx.rate()),
                fx.ratePublishedAt().truncatedTo(ChronoUnit.SECONDS));
    }

    /** 100.00 → 100 y 10.50 → 10.5, sin notación científica (stripTrailingZeros solo daría 1E+2). */
    private static BigDecimal plain(BigDecimal value) {
        BigDecimal stripped = value.stripTrailingZeros();
        return stripped.scale() < 0 ? stripped.setScale(0) : stripped;
    }
}
