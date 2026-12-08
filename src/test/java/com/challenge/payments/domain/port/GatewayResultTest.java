package com.challenge.payments.domain.port;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.challenge.payments.domain.exception.DomainValidationException;
import com.challenge.payments.domain.model.OperationReference;
import org.junit.jupiter.api.Test;

/** GatewayResult y OperationReference. */
class GatewayResultTest {

    @Test
    void approvedCarriesTheExternalReference() {
        GatewayResult result = new GatewayResult.Approved("auth-123");

        assertThat(result.isApproved()).isTrue();
        assertThat(((GatewayResult.Approved) result).reference()).isEqualTo("auth-123");
    }

    @Test
    void declinedCarriesTheReason() {
        GatewayResult result = new GatewayResult.Declined("insufficient funds");

        assertThat(result.isApproved()).isFalse();
        assertThat(((GatewayResult.Declined) result).reason()).isEqualTo("insufficient funds");
    }

    @Test
    void anApprovalWithoutReferenceOrADeclineWithoutReasonIsABug() {
        assertThatThrownBy(() -> new GatewayResult.Approved(" ")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new GatewayResult.Declined(null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void operationReferenceJoinsTransactionAndStep() {
        assertThat(OperationReference.of("abc123", "capture").value()).isEqualTo("abc123:capture");
        assertThat(OperationReference.of("abc123", "capture")).isEqualTo(OperationReference.of("abc123", "capture"));
        assertThat(OperationReference.of("abc123", "capture")).hasToString("abc123:capture");
    }

    @Test
    void operationReferenceRequiresBothParts() {
        assertThatThrownBy(() -> OperationReference.of("", "capture")).isInstanceOf(DomainValidationException.class);
        assertThatThrownBy(() -> OperationReference.of("abc123", null)).isInstanceOf(DomainValidationException.class);
    }
}
