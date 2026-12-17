package com.chamani.order_allocation_engine.outbox;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Meters of the outbox. The two gauges are read from the table on a schedule, not per scrape (as reservations.active);
 * they describe the shared table, so every instance reports the same value: aggregate them with max, not sum.
 */
@Component
public class OutboxMetrics {

    public static final String PENDING = "outbox.pending";
    public static final String OLDEST_PENDING_AGE = "outbox.oldest.pending.age";
    public static final String PUBLISHED = "outbox.published";
    public static final String PUBLISH_FAILURES = "outbox.publish.failures";

    private static final Logger log = LoggerFactory.getLogger(OutboxMetrics.class);

    private final OutboxStore store;
    private final boolean gaugesEnabled;
    private final AtomicLong pendingCount = new AtomicLong();
    private final AtomicLong oldestPendingAgeMillis = new AtomicLong();
    private final Counter publishedCounter;
    private final Counter failures;

    public OutboxMetrics(MeterRegistry registry, OutboxStore store, OutboxProperties properties) {
        this.store = store;
        this.gaugesEnabled = properties.metrics().enabled();
        Gauge.builder(PENDING, pendingCount, AtomicLong::get)
                .description("Events in the outbox that the broker has not confirmed yet")
                .strongReference(true)
                .register(registry);
        Gauge.builder(OLDEST_PENDING_AGE, oldestPendingAgeMillis, age -> age.get() / 1000.0)
                .description("Age of the oldest pending outbox event, 0 when there is none")
                .baseUnit("seconds")
                .strongReference(true)
                .register(registry);
        publishedCounter = Counter.builder(PUBLISHED)
                .description("Outbox events published and confirmed by the broker")
                .register(registry);
        failures = Counter.builder(PUBLISH_FAILURES)
                .description("Failed attempts to publish an outbox event")
                .register(registry);
    }

    void record(int publishedCount, int failedCount) {
        publishedCounter.increment(publishedCount);
        failures.increment(failedCount);
    }

    @Scheduled(fixedDelayString = "${outbox.metrics.refresh-interval:5s}")
    public void scheduledRefresh() {
        if (!gaugesEnabled) {
            return;
        }
        try {
            refresh();
        } catch (RuntimeException e) {
            log.warn("Could not refresh the outbox gauges, keeping the last values", e);
        }
    }

    /** Re-reads both gauges from the table. */
    public void refresh() {
        OutboxStore.Backlog backlog = store.backlog();
        pendingCount.set(backlog.pending());
        oldestPendingAgeMillis.set(backlog.oldestAge().toMillis());
    }
}
