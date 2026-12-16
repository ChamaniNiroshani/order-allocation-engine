package com.chamani.order_allocation_engine.outbox;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/**
 * Settings of the outbox relay (docs/adr/0013).
 *
 * @param relay           whether this instance publishes pending events; events are written either way
 * @param pollInterval    pause between two polls of the outbox table
 * @param batchSize       events claimed, published and confirmed in one transaction
 * @param confirmTimeout  longest wait for the broker to confirm a batch
 * @param initialBackoff  wait after the first failed publish; it doubles with every further failure
 * @param maxBackoff      upper bound of that wait, so also the longest delay after the broker returns
 * @param retention       how long published events are kept
 * @param cleanupInterval pause between two runs of the job that deletes them
 * @param inspectionQueue a bounded queue that receives every event, so that events can be looked at and are routable
 * @param metrics         whether the gauges are read from the table
 */
@ConfigurationProperties("outbox")
public record OutboxProperties(
        @DefaultValue Relay relay,
        @DefaultValue("1s") Duration pollInterval,
        @DefaultValue("100") int batchSize,
        @DefaultValue("5s") Duration confirmTimeout,
        @DefaultValue("1s") Duration initialBackoff,
        @DefaultValue("30s") Duration maxBackoff,
        @DefaultValue("7d") Duration retention,
        @DefaultValue("1h") Duration cleanupInterval,
        @DefaultValue InspectionQueue inspectionQueue,
        @DefaultValue Metrics metrics) {

    public record Relay(@DefaultValue("true") boolean enabled) {
    }

    public record Metrics(@DefaultValue("true") boolean enabled, @DefaultValue("5s") Duration refreshInterval) {
    }

    public record InspectionQueue(@DefaultValue("true") boolean enabled,
                                  @DefaultValue("oae.events.inspect") String name,
                                  @DefaultValue("24h") Duration ttl,
                                  @DefaultValue("10000") int maxLength) {
    }

    public OutboxProperties {
        if (batchSize < 1) {
            throw new IllegalArgumentException("outbox.batch-size must be at least 1");
        }
        if (!pollInterval.isPositive() || !confirmTimeout.isPositive() || !initialBackoff.isPositive()
                || !retention.isPositive() || !cleanupInterval.isPositive()) {
            throw new IllegalArgumentException("outbox durations must be positive");
        }
        if (maxBackoff.compareTo(initialBackoff) < 0) {
            throw new IllegalArgumentException("outbox.max-backoff must not be below outbox.initial-backoff");
        }
    }

    /** initialBackoff * 2^(attempts - 1), at most maxBackoff. */
    public Duration backoffAfter(int attempts) {
        Duration delay = initialBackoff;
        for (int i = 1; i < attempts && delay.compareTo(maxBackoff) < 0; i++) {
            delay = delay.multipliedBy(2);
        }
        return delay.compareTo(maxBackoff) < 0 ? delay : maxBackoff;
    }
}
