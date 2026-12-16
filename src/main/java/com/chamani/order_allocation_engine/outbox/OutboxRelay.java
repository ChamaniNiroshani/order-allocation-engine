package com.chamani.order_allocation_engine.outbox;

import com.chamani.order_allocation_engine.exception.RateLimitedWarn;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Publishes pending outbox events. One batch is one transaction: claim the rows (SKIP LOCKED), publish them, wait for
 * the broker's confirms, record the outcome, commit. A row is marked published only after its confirm, so a crash in
 * between publishes it again: delivery is at-least-once.
 *
 * The row locks are held while the broker is being talked to. That is bounded by outbox.confirm-timeout, and no
 * request waits on these rows: the business transactions only insert.
 *
 * The scheduled entry point does nothing when outbox.relay.enabled=false; tests call {@link #publishBatch()}.
 */
@Component
public class OutboxRelay {

    /** What one batch did. */
    public record Result(int claimed, int published, int failed) {
    }

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);
    private static final ThreadLocal<Boolean> POLLING = new ThreadLocal<>();

    private final OutboxStore store;
    private final OutboxPublisher publisher;
    private final OutboxProperties properties;
    private final OutboxMetrics metrics;
    private final TransactionTemplate transaction;
    private final RateLimitedWarn publishWarn = new RateLimitedWarn(30_000);

    public OutboxRelay(OutboxStore store, OutboxPublisher publisher, OutboxProperties properties,
                       PlatformTransactionManager transactionManager, OutboxMetrics metrics) {
        this.metrics = metrics;
        this.store = store;
        this.publisher = publisher;
        this.properties = properties;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    static boolean isPolling() {
        return POLLING.get() != null;
    }

    @Scheduled(fixedDelayString = "${outbox.poll-interval:1s}", initialDelayString = "${outbox.poll-interval:1s}")
    public void scheduledRun() {
        if (!properties.relay().enabled()) {
            return;
        }
        POLLING.set(Boolean.TRUE);
        try {
            Result result;
            do {                                    // drain a backlog without waiting for the next poll
                result = publishBatch();
            } while (result.claimed() == properties.batchSize() && result.failed() == 0);
        } catch (RuntimeException e) {
            log.warn("Outbox relay run failed, will retry on the next poll", e);
        } finally {
            POLLING.remove();
        }
    }

    /** Claims, publishes and records one batch in one transaction. */
    public Result publishBatch() {
        Result result = transaction.execute(status -> {
            List<OutboxEvent> events = store.claimPending(properties.batchSize());
            List<Sent> sent = new ArrayList<>(events.size());
            int failed = 0;
            for (OutboxEvent event : events) {
                try {
                    sent.add(new Sent(event, publisher.publish(event)));
                } catch (AmqpException e) {
                    // No broker: trying the rest would only repeat the connection timeout. They stay due.
                    fail(event, e);
                    failed++;
                    break;
                } catch (RuntimeException e) {
                    fail(event, e);
                    failed++;
                }
            }

            long deadline = System.nanoTime() + properties.confirmTimeout().toNanos();
            int published = 0;
            for (Sent message : sent) {
                Throwable failure = awaitConfirm(message.confirm(), deadline);
                if (failure == null) {
                    store.markPublished(message.event().id());
                    published++;
                } else {
                    fail(message.event(), failure);
                    failed++;
                }
            }
            return new Result(events.size(), published, failed);
        });
        metrics.record(result.published(), result.failed());        // counted once the outcome is committed
        return result;
    }

    private record Sent(OutboxEvent event, CompletableFuture<Void> confirm) {
    }

    /** @return null if confirmed, otherwise why not */
    private static Throwable awaitConfirm(CompletableFuture<Void> confirm, long deadlineNanos) {
        try {
            confirm.get(Math.max(0, deadlineNanos - System.nanoTime()), TimeUnit.NANOSECONDS);
            return null;
        } catch (ExecutionException e) {
            return e.getCause();
        } catch (TimeoutException e) {
            return new IllegalStateException("No publisher confirm within the timeout");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return e;
        }
    }

    private void fail(OutboxEvent event, Throwable failure) {
        Duration retryIn = properties.backoffAfter(event.attempts() + 1);
        String error = failure.getClass().getSimpleName() + ": " + failure.getMessage();
        store.markFailed(event.id(), error, retryIn);
        publishWarn.warn(log, "Could not publish outbox event {} ({}), next attempt in {} ms: {}",
                event.id(), event.eventType(), retryIn.toMillis(), error);
    }
}
