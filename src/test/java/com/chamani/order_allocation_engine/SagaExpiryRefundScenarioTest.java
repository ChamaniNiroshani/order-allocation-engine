package com.chamani.order_allocation_engine;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.chamani.order_allocation_engine.consumer.RefundEventHandler;
import com.chamani.order_allocation_engine.consumer.RefundFailedException;
import com.chamani.order_allocation_engine.model.OrderStatus;
import com.chamani.order_allocation_engine.payment.FakePaymentGateway;
import com.chamani.order_allocation_engine.saga.CheckoutSteps;
import com.chamani.order_allocation_engine.saga.ReservationExpiryJob;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static com.chamani.order_allocation_engine.consumer.IdempotentConsumer.Outcome.DUPLICATE;
import static com.chamani.order_allocation_engine.consumer.IdempotentConsumer.Outcome.PROCESSED;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * A reservation can expire after its payment was already taken. The expiry only records the event; the consumer of
 * that event gives the money back.
 */
class SagaExpiryRefundScenarioTest extends AbstractSagaScenarioTest {

    @Autowired
    private CheckoutSteps steps;

    @Autowired
    private ReservationExpiryJob job;

    @MockitoSpyBean
    private FakePaymentGateway spiedGateway;

    /** Nothing stale may be left over, so each run of the job touches only this test's order. */
    @BeforeEach
    void drainLeftovers() {
        job.expireStale();
        job.recoverPaid();
    }

    private UUID reserveStale(UUID itemId, String key) {
        UUID orderId = steps.reserve(itemId, 4, key, "hash").order().getOrderId();
        jdbc.update("UPDATE orders SET reserved_at = now() - interval '10 minutes' WHERE order_id = ?", orderId);
        return orderId;
    }

    @Test
    void crashAfterTheCharge_theExpiryReleasesTheStock_andTheEventRefundsExactlyOnce() {
        UUID itemId = newItem(10);
        String key = newKey();
        UUID orderId = reserveStale(itemId, key);
        // Charged, then the process died before the payment was recorded: the order is still RESERVED.
        assertTrue(spiedGateway.charge(orderId, BigDecimal.TEN, key).isApproved());
        assertEquals(OrderStatus.RESERVED, order(key).getStatus());
        assertStock(itemId, 6, 4);

        AtomicBoolean inTransaction = new AtomicBoolean(true);
        doAnswer(invocation -> {
            inTransaction.set(TransactionSynchronizationManager.isActualTransactionActive());
            return invocation.callRealMethod();
        }).when(spiedGateway).refund(key);
        double refunds = counter("saga.refunds");
        double failures = counter("saga.refund.failures");

        job.expireStale();

        assertEquals(OrderStatus.EXPIRED, order(key).getStatus());
        assertStock(itemId, 10, 0);
        verify(spiedGateway, never()).refund(key);                      // the job records, it does not call

        assertEquals(List.of(PROCESSED), deliverRefundEvents(orderId));
        assertEquals(List.of(DUPLICATE), deliverRefundEvents(orderId), "a redelivery must not refund again");

        verify(spiedGateway, times(1)).refund(key);
        assertFalse(inTransaction.get(), "no transaction may be open during the gateway call");
        assertEquals(1, spiedGateway.chargeCount(key));
        assertEquals(1, spiedGateway.refundCount(key), "exactly one refund");
        assertEquals(refunds + 1, counter("saga.refunds"));
        assertEquals(failures, counter("saga.refund.failures"));
        assertEquals(List.of("PENDING->RESERVED", "RESERVED->EXPIRED", "REFUND_REQUESTED"), actions(orderId));
    }

    @Test
    void neverChargedOrder_isStillRefunded_whichIsANoOp() {
        UUID itemId = newItem(10);
        String key = newKey();
        UUID orderId = reserveStale(itemId, key);

        assertEquals(1, job.expireStale());
        deliverRefundEvents(orderId);

        verify(spiedGateway, times(1)).refund(key);
        assertEquals(0, spiedGateway.chargeCount(key), "nothing was charged");
        assertEquals(0, spiedGateway.refundCount(key), "so nothing was paid back");
        assertEquals("Reservation expired", order(key).getFailureReason(), "the order must not claim a refund");
        assertStock(itemId, 10, 0);
        assertEquals(List.of("PENDING->RESERVED", "RESERVED->EXPIRED", "REFUND_REQUESTED"), actions(orderId));
    }

    @Test
    void failedRefund_isNotMarkedProcessed_soTheRedeliveryRefunds() {
        UUID itemId = newItem(10);
        String key = newKey();
        UUID orderId = reserveStale(itemId, key);
        spiedGateway.charge(orderId, BigDecimal.TEN, key);
        job.expireStale();
        doThrow(new IllegalStateException("gateway down for " + key)).when(spiedGateway).refund(key);
        double refunds = counter("saga.refunds");
        double failures = counter("saga.refund.failures");

        Logger handlerLogger = (Logger) LoggerFactory.getLogger(RefundEventHandler.class);
        ListAppender<ILoggingEvent> logs = new ListAppender<>();
        logs.start();
        handlerLogger.addAppender(logs);
        try {
            assertThrows(RefundFailedException.class, () -> deliverRefundEvents(orderId));
        } finally {
            handlerLogger.detachAppender(logs);
        }

        assertEquals(failures + 1, counter("saga.refund.failures"));
        assertEquals(refunds, counter("saga.refunds"));
        assertEquals(List.of("PENDING->RESERVED", "RESERVED->EXPIRED"), actions(orderId));
        assertEquals(1, logs.list.size());
        ILoggingEvent warning = logs.list.get(0);
        assertEquals(Level.WARN, warning.getLevel());
        assertTrue(warning.getFormattedMessage().contains(orderId.toString()), warning.getFormattedMessage());
        assertFalse(warning.getFormattedMessage().contains(key), "the idempotency key is never logged");

        reset(spiedGateway);                                            // the gateway is back
        assertEquals(List.of(PROCESSED), deliverRefundEvents(orderId));
        assertEquals(1, spiedGateway.refundCount(key));
    }
}
