package com.payments.payment;

import static com.payments.payment.PaymentStatus.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.payments.common.web.ApiException;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PaymentStatusTest {

    @Test
    void happyPathTransitionsAreAllowed() {
        assertThat(CREATED.canTransitionTo(AUTHORIZED)).isTrue();
        assertThat(AUTHORIZED.canTransitionTo(CAPTURED)).isTrue();
        assertThat(CAPTURED.canTransitionTo(SETTLED)).isTrue();
        assertThat(SETTLED.canTransitionTo(REFUNDED)).isTrue();
        assertThat(CAPTURED.canTransitionTo(REFUNDED)).isTrue();
    }

    @Test
    void finalStatesAreFinal() {
        for (PaymentStatus target : PaymentStatus.values()) {
            assertThat(DECLINED.canTransitionTo(target)).isFalse();
            assertThat(FAILED.canTransitionTo(target)).isFalse();
            assertThat(REFUNDED.canTransitionTo(target)).isFalse();
        }
    }

    @Test
    void cannotRefundBeforeCapture() {
        assertThat(AUTHORIZED.canTransitionTo(REFUNDED)).isFalse();
        assertThat(CREATED.canTransitionTo(CAPTURED)).isFalse();
    }

    @Test
    void paymentRejectsIllegalTransitionWith409() {
        Payment p = new Payment();
        p.setId(UUID.randomUUID());
        p.setStatus(DECLINED);
        assertThatThrownBy(() -> p.transitionTo(CAPTURED))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("cannot move from DECLINED to CAPTURED");
    }
}
