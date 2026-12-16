package com.chamani.order_allocation_engine.consumer;

import com.chamani.order_allocation_engine.logging.OrderMdc;
import com.chamani.order_allocation_engine.metrics.AllocationMetrics;
import com.chamani.order_allocation_engine.model.Order;
import com.chamani.order_allocation_engine.model.OrderStatus;
import com.chamani.order_allocation_engine.outbox.OutboxEventType;
import com.chamani.order_allocation_engine.payment.PaymentGateway;
import com.chamani.order_allocation_engine.payment.PaymentProperties;
import com.chamani.order_allocation_engine.repository.OrderRepository;
import com.chamani.order_allocation_engine.saga.CheckoutOrchestrator;
import com.chamani.order_allocation_engine.saga.CheckoutSteps;
import com.chamani.order_allocation_engine.saga.ReservationExpiryService;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Refunds the payment of an order that ended without keeping it (#28): {@code ReservationExpired}, where the order may
 * have been charged, and {@code LatePaymentReceived}, where it was. The refund is by idempotency key, so asking twice,
 * or for a key that was never charged, does nothing. The key is read from the order: events do not carry it.
 */
@Component
public class RefundEventHandler {

    private static final Logger log = LoggerFactory.getLogger(RefundEventHandler.class);

    private final OrderRepository orderRepository;
    private final PaymentGateway paymentGateway;
    private final IdempotentConsumer consumer;
    private final ReservationExpiryService expiryService;
    private final CheckoutSteps steps;
    private final AllocationMetrics metrics;
    private final ObservationRegistry observations;
    private final Duration timeout;
    /** Runs the refund call so that the consumer can stop waiting for it. */
    private final ExecutorService gatewayCalls = Executors.newVirtualThreadPerTaskExecutor();

    public RefundEventHandler(OrderRepository orderRepository, PaymentGateway paymentGateway, IdempotentConsumer consumer,
                              ReservationExpiryService expiryService, CheckoutSteps steps, AllocationMetrics metrics,
                              ObservationRegistry observations, PaymentProperties paymentProperties) {
        this.orderRepository = orderRepository;
        this.paymentGateway = paymentGateway;
        this.consumer = consumer;
        this.expiryService = expiryService;
        this.steps = steps;
        this.metrics = metrics;
        this.observations = observations;
        this.timeout = paymentProperties.timeout();
    }

    @PreDestroy
    void stopGatewayCalls() {
        gatewayCalls.shutdownNow();
    }

    /**
     * @throws InvalidMessageException if this event can never be handled
     * @throws RefundFailedException   if the gateway failed or did not answer in payment.timeout: deliver it again
     */
    public IdempotentConsumer.Outcome handle(EventMessage event) {
        Order order = orderRepository.findById(event.orderId())
                .orElseThrow(() -> new InvalidMessageException("Unknown order " + event.orderId()));
        // never give money back for an order that is still going to be delivered
        if (order.getStatus() != OrderStatus.EXPIRED && order.getStatus() != OrderStatus.CANCELLED) {
            throw new InvalidMessageException("Order " + event.orderId() + " is " + order.getStatus() + ", nothing to refund");
        }
        try (var ignored = OrderMdc.put(order.getOrderId())) {
            IdempotentConsumer.Outcome outcome = consumer.process(event.messageId(), event.type().wireName(),
                    () -> refund(order), () -> record(event));
            if (outcome == IdempotentConsumer.Outcome.PROCESSED) {
                metrics.refund();
            }
            return outcome;
        }
    }

    /** The database work, in the transaction that marks the message processed. */
    private void record(EventMessage event) {
        if (event.type() == OutboxEventType.LATE_PAYMENT_RECEIVED) {
            steps.recordRefund(event.orderId());                    // a no-op if the saga recorded it already
        } else {
            expiryService.recordRefundRequest(event.orderId());
        }
    }

    /** No transaction and no row lock is open here. */
    private void refund(Order order) {
        Future<?> call = gatewayCalls.submit(() -> Observation
                .createNotStarted(CheckoutOrchestrator.GATEWAY_REFUND, observations)
                .highCardinalityKeyValue("order.id", order.getOrderId().toString())
                .observe(() -> paymentGateway.refund(order.getIdempotencyKey())));
        try {
            call.get(timeout.toNanos(), TimeUnit.NANOSECONDS);
        } catch (TimeoutException e) {
            call.cancel(true);
            throw failed(order, "no answer within " + timeout.toMillis() + " ms");
        } catch (ExecutionException e) {
            throw failed(order, e.getCause().getClass().getName());
        } catch (InterruptedException e) {
            call.cancel(true);
            Thread.currentThread().interrupt();
            throw failed(order, "interrupted");
        }
    }

    private RefundFailedException failed(Order order, String reason) {
        metrics.refundFailure();
        // never the gateway's message: it can carry the idempotency key, which is not logged
        log.warn("Refund failed for order {} ({})", order.getOrderId(), reason);
        return new RefundFailedException(reason);
    }
}
