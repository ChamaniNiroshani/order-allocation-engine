package com.chamani.order_allocation_engine.ratelimit;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

/**
 * {@code rate-limit.*}. The Redis connection itself is the usual {@code spring.data.redis.*}.
 *
 * @param enabled           off: no filter and no Redis connection
 * @param redisTimeout      longest a request waits for Redis before it is let through unlimited
 * @param trustForwardedFor count by the right-most {@code X-Forwarded-For} entry; only behind a proxy that appends it
 * @param demoHeavy         limit per client IP on {@code POST /api/demo/concurrency-runs}
 * @param demo              limit per client IP on every other {@code /api/demo/**}
 * @param api               limit per client IP on every other {@code /api/**}
 */
@ConfigurationProperties("rate-limit")
@Validated
public record RateLimitProperties(
        @DefaultValue("true") boolean enabled,
        @DefaultValue("500ms") @NotNull @DurationMin(millis = 1) Duration redisTimeout,
        @DefaultValue("false") boolean trustForwardedFor,
        @NotNull @Valid Limit demoHeavy,
        @NotNull @Valid Limit demo,
        @NotNull @Valid Limit api) {

    /**
     * A token bucket: it holds {@code requests} tokens (the largest burst) and refills them evenly over {@code period}.
     */
    public record Limit(@Min(1) long requests, @NotNull @DurationMin(seconds = 1) Duration period) {
    }

    public Limit limit(RateLimitPolicy policy) {
        return switch (policy) {
            case DEMO_HEAVY -> demoHeavy;
            case DEMO -> demo;
            case API -> api;
        };
    }
}
