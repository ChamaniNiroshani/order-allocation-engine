package com.chamani.order_allocation_engine.demo;

import com.chamani.order_allocation_engine.payment.FakePaymentGateway;
import com.chamani.order_allocation_engine.payment.FakePaymentProperties;
import com.chamani.order_allocation_engine.payment.PaymentResult;
import com.chamani.order_allocation_engine.payment.PaymentTimeoutException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Random;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** What FakePaymentGateway does with a forced outcome, with the demo switch on and off. */
class DemoPaymentGatewayTest {

    private static final BigDecimal AMOUNT = new BigDecimal("10.00");

    /** latency and timeout are 0 so the test does not sleep; the random settings would make every charge fail. */
    private static FakePaymentGateway gateway(boolean demoEnabled, double failureRate) {
        return new FakePaymentGateway(new FakePaymentProperties(failureRate, 0, 0.0, 0), new Random(1), demoEnabled);
    }

    private static PaymentResult charge(FakePaymentGateway gateway, DemoPayment forced, String key) {
        try (DemoContext.Scope ignored = DemoContext.withPayment(forced)) {
            return gateway.charge(UUID.randomUUID(), AMOUNT, key);
        }
    }

    @Test
    void demoOn_decline_declinesEvenThoughNothingIsConfiguredToFail() {
        PaymentResult result = charge(gateway(true, 0.0), DemoPayment.DECLINE, "k-decline");

        assertThat(result.isApproved()).isFalse();
    }

    @Test
    void demoOn_approve_approvesEvenThoughEveryChargeIsConfiguredToFail() {
        PaymentResult result = charge(gateway(true, 1.0), DemoPayment.APPROVE, "k-approve");

        assertThat(result.isApproved()).isTrue();
    }

    @Test
    void demoOn_timeout_throws_andTheMoneyWasTaken() {
        FakePaymentGateway gateway = gateway(true, 0.0);

        assertThatThrownBy(() -> charge(gateway, DemoPayment.TIMEOUT, "k-timeout")).isInstanceOf(PaymentTimeoutException.class);
        assertThat(gateway.chargeCount("k-timeout")).isEqualTo(1);     // charged, answer lost: the refund path must run
    }

    @Test
    void demoOn_noForcedOutcome_followsTheConfiguredRates() {
        assertThat(charge(gateway(true, 1.0), null, "k-rate").isApproved()).isFalse();
        assertThat(charge(gateway(true, 0.0), null, "k-rate2").isApproved()).isTrue();
    }

    @Test
    void demoOn_aRetryOfTheSameKey_getsTheSameAnswer_andNeverChargesTwice() {
        FakePaymentGateway gateway = gateway(true, 0.0);

        charge(gateway, DemoPayment.APPROVE, "k-same");
        PaymentResult retry = charge(gateway, DemoPayment.DECLINE, "k-same");   // a different ask for the same key is ignored

        assertThat(retry.isApproved()).isTrue();
        assertThat(gateway.chargeCount("k-same")).isEqualTo(1);
    }

    @Test
    void demoOff_aForcedOutcomeIsIgnored() {
        assertThat(charge(gateway(false, 0.0), DemoPayment.DECLINE, "k-off-1").isApproved()).isTrue();
        assertThat(charge(gateway(false, 1.0), DemoPayment.APPROVE, "k-off-2").isApproved()).isFalse();
        FakePaymentGateway gateway = gateway(false, 0.0);
        assertThat(charge(gateway, DemoPayment.TIMEOUT, "k-off-3").isApproved()).isTrue();   // no exception
    }
}
