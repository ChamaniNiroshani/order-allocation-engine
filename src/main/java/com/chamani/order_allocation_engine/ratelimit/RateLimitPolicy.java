package com.chamani.order_allocation_engine.ratelimit;

import java.util.Locale;

/** The named limits. Which requests fall under which one is decided by {@link RateLimitFilter}. */
public enum RateLimitPolicy {

    /** {@code POST /api/demo/concurrency-runs}: one call fires hundreds of orders. */
    DEMO_HEAVY,
    /** Every other {@code /api/demo/**} call, such as the reset. */
    DEMO,
    /** Every other {@code /api/**} call. */
    API;

    /** The name used in bucket keys, metric tags and the 429 body. */
    public String id() {
        return name().toLowerCase(Locale.ROOT).replace('_', '-');
    }
}
