package com.challenge.payments.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.challenge.payments.api.dto.BankTransferRequest;
import com.challenge.payments.api.dto.CardPaymentRequest;
import com.challenge.payments.api.dto.MerchantDto;
import com.challenge.payments.api.dto.P2PTransferRequest;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import java.math.BigDecimal;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Validación de la forma del request (Bean Validation): todos los errores juntos, con el campo que falló.
 */
class RequestValidationTest {

    private static jakarta.validation.ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll
    static void setUp() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void tearDown() {
        factory.close();
    }

    @Test
    void theStatementExamplesAreValid() {
        assertThat(validator.validate(new CardPaymentRequest("43211234", "113411", new BigDecimal("100"), "USD",
                new MerchantDto("Amazon", "12309"), 5411))).isEmpty();
        assertThat(validator.validate(new BankTransferRequest("113411", new BigDecimal("250"), "EUR",
                "BANK123", "DE89370400440532013000"))).isEmpty();
        assertThat(validator.validate(new P2PTransferRequest("113411", "113412", new BigDecimal("50"), "USD",
                "Cena en restaurante"))).isEmpty();
    }

    @Test
    void reportsAllMissingFieldsAtOnce() {
        Set<String> fields = invalidFields(new CardPaymentRequest(null, " ", null, null, null, null));

        assertThat(fields).containsExactlyInAnyOrder("cardId", "userId", "amount", "currency", "merchant", "mccCode");
    }

    @Test
    void validatesTheNestedMerchant() {
        Set<String> fields = invalidFields(new CardPaymentRequest("43211234", "113411", BigDecimal.TEN, "USD",
                new MerchantDto("", null), 5411));

        assertThat(fields).containsExactlyInAnyOrder("merchant.name", "merchant.merchantId");
    }

    @Test
    void rejectsLowercaseCurrencyNegativeAmountAndInvalidMcc() {
        Set<String> fields = invalidFields(new CardPaymentRequest("43211234", "113411", new BigDecimal("-1"), "usd",
                new MerchantDto("Amazon", "12309"), 12345));

        assertThat(fields).containsExactlyInAnyOrder("amount", "currency", "mccCode");
    }

    @Test
    void rejectsAmountsThatDoNotFitTheColumn() {
        Set<String> fields = invalidFields(new P2PTransferRequest("113411", "113412",
                new BigDecimal("1.12345"), "USD", null));

        assertThat(fields).containsExactly("amount");
    }

    @Test
    void p2pNoteIsOptionalButLimited() {
        assertThat(validator.validate(new P2PTransferRequest("113411", "113412", BigDecimal.ONE, "USD", null)))
                .isEmpty();
        assertThat(invalidFields(new P2PTransferRequest("113411", "113412", BigDecimal.ONE, "USD", "x".repeat(256))))
                .containsExactly("note");
    }

    private static <T> Set<String> invalidFields(T request) {
        Set<ConstraintViolation<T>> violations = validator.validate(request);
        return violations.stream().map(v -> v.getPropertyPath().toString()).collect(Collectors.toSet());
    }
}
