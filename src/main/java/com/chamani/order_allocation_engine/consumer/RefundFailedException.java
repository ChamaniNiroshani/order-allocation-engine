package com.chamani.order_allocation_engine.consumer;

/** The gateway did not take the refund. No cause is attached: a gateway's message can carry the idempotency key. */
public class RefundFailedException extends RuntimeException {

    public RefundFailedException(String reason) {
        super("Refund failed: " + reason);
    }
}
