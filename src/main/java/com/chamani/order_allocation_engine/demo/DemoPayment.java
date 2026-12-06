package com.chamani.order_allocation_engine.demo;

/** How the fake payment gateway should answer one checkout, when the demo console asks (X-Demo-Payment). */
public enum DemoPayment {
    /** The charge succeeds. */
    APPROVE,
    /** The card is declined. */
    DECLINE,
    /** The money is taken but the answer never arrives: the gateway times out. */
    TIMEOUT
}
