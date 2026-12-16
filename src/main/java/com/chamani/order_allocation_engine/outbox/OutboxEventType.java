package com.chamani.order_allocation_engine.outbox;

/**
 * The order events of the checkout saga, one per state change. The name is the routing key on the {@code oae.events}
 * exchange and the {@code event-type} message header, so renaming a constant breaks consumers.
 */
public enum OutboxEventType {

    /** PENDING -> RESERVED */
    ORDER_RESERVED("OrderReserved"),
    /** PENDING -> FAILED: not enough stock */
    ORDER_FAILED("OrderFailed"),
    /** RESERVED -> PAID */
    ORDER_PAID("OrderPaid"),
    /** PAID -> CONFIRMED */
    ORDER_CONFIRMED("OrderConfirmed"),
    /** RESERVED -> CANCELLED: payment declined or timed out */
    ORDER_CANCELLED("OrderCancelled"),
    /** RESERVED -> EXPIRED. The order may have been charged: a refund by idempotency key is owed. */
    RESERVATION_EXPIRED("ReservationExpired"),
    /** A payment that arrived after the order ended was given back (no status change) */
    PAYMENT_REFUNDED("PaymentRefunded"),
    /** The gateway approved a payment after the order had ended: that money has to go back */
    LATE_PAYMENT_RECEIVED("LatePaymentReceived");

    private final String wireName;

    OutboxEventType(String wireName) {
        this.wireName = wireName;
    }

    public String wireName() {
        return wireName;
    }
}
