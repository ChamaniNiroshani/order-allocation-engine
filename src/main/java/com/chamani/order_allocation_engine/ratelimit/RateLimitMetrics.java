package com.chamani.order_allocation_engine.ratelimit;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;

import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;

/** {@code rate_limit_requests_total{policy, outcome}}: one count per request that falls under a policy. */
public class RateLimitMetrics {

    public static final String REQUESTS = "rate.limit.requests";

    /** BYPASSED: let through without a decision because Redis did not answer. */
    public enum Outcome { ALLOWED, REJECTED, BYPASSED }

    private final Map<RateLimitPolicy, Map<Outcome, Counter>> counters = new EnumMap<>(RateLimitPolicy.class);

    public RateLimitMetrics(MeterRegistry registry) {
        for (RateLimitPolicy policy : RateLimitPolicy.values()) {
            Map<Outcome, Counter> byOutcome = new EnumMap<>(Outcome.class);
            for (Outcome outcome : Outcome.values()) {
                // registered up front so every series exists (at 0) before its first event and rate() works
                byOutcome.put(outcome, Counter.builder(REQUESTS)
                        .description("Requests under a rate limit, by policy and what happened to them")
                        .tag("policy", policy.id())
                        .tag("outcome", outcome.name().toLowerCase(Locale.ROOT))
                        .register(registry));
            }
            counters.put(policy, byOutcome);
        }
    }

    public void count(RateLimitPolicy policy, Outcome outcome) {
        counters.get(policy).get(outcome).increment();
    }
}
