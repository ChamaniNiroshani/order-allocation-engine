package com.chamani.order_allocation_engine.consumer;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Meters of the consumer. The dead-letter depth is read from the broker on a schedule; while the broker is away it keeps
 * its last value. The queue is shared, so every instance reports the same depth: aggregate with max, not sum.
 */
@Component
public class ConsumerMetrics {

    public static final String CONSUMED = "consumer.messages.consumed";
    public static final String DUPLICATES = "consumer.messages.duplicates";
    public static final String RETRIED = "consumer.messages.retried";
    public static final String DEAD_LETTERED = "consumer.messages.dead.lettered";
    public static final String DLQ_DEPTH = "consumer.dlq.depth";

    private static final Logger log = LoggerFactory.getLogger(ConsumerMetrics.class);

    private final AmqpAdmin amqpAdmin;
    private final boolean gaugeEnabled;
    private final AtomicLong depth = new AtomicLong();
    private final Counter consumedCounter;
    private final Counter duplicateCounter;
    private final Counter retriedCounter;
    private final Counter invalid;
    private final Counter exhausted;

    public ConsumerMetrics(MeterRegistry registry, AmqpAdmin amqpAdmin,
                           @Value("${consumer.metrics.enabled:true}") boolean gaugeEnabled) {
        this.amqpAdmin = amqpAdmin;
        this.gaugeEnabled = gaugeEnabled;
        consumedCounter = counter(registry, CONSUMED, "Messages whose work was done");
        duplicateCounter = counter(registry, DUPLICATES, "Redeliveries of an already processed message, skipped");
        retriedCounter = counter(registry, RETRIED, "Failed messages moved to a retry queue");
        invalid = deadLettered(registry, "invalid");
        exhausted = deadLettered(registry, "exhausted");
        Gauge.builder(DLQ_DEPTH, depth, AtomicLong::get)
                .description("Messages waiting in the dead-letter queue")
                .strongReference(true)
                .register(registry);
    }

    private static Counter counter(MeterRegistry registry, String name, String description) {
        return Counter.builder(name).description(description).register(registry);
    }

    private static Counter deadLettered(MeterRegistry registry, String reason) {
        return Counter.builder(DEAD_LETTERED)
                .description("Messages moved to the dead-letter queue")
                .tag("reason", reason)
                .register(registry);
    }

    void handled(IdempotentConsumer.Outcome outcome) {
        (outcome == IdempotentConsumer.Outcome.DUPLICATE ? duplicateCounter : consumedCounter).increment();
    }

    void retried() {
        retriedCounter.increment();
    }

    /** @param isInvalid true: it could never succeed; false: every retry failed */
    void deadLettered(boolean isInvalid) {
        (isInvalid ? invalid : exhausted).increment();
    }

    @Scheduled(fixedDelayString = "${consumer.metrics.refresh-interval:5s}")
    public void scheduledRefresh() {
        if (!gaugeEnabled) {
            return;
        }
        try {
            refresh();
        } catch (RuntimeException e) {
            log.debug("Could not read the depth of the dead-letter queue, keeping the last value", e);
        }
    }

    /** Re-reads the depth from the broker. */
    public void refresh() {
        var info = amqpAdmin.getQueueInfo(ConsumerRabbitConfiguration.DEAD_LETTER_QUEUE);
        if (info != null) {
            depth.set(info.getMessageCount());
        }
    }
}
