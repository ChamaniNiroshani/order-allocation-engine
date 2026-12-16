package com.chamani.order_allocation_engine.consumer;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;
import java.util.List;

/**
 * Settings of the consumer (docs/adr/0014).
 *
 * @param retryDelays    wait before the 1st, 2nd ... redelivery of a failed message; after the last one fails too, the
 *                       message goes to the dead-letter queue. Each distinct delay is a queue of its own.
 * @param confirmTimeout longest wait for the broker to confirm a message moved to a retry or dead-letter queue
 */
@ConfigurationProperties("consumer")
public record ConsumerProperties(
        @DefaultValue({"1s", "10s", "1m", "5m"}) List<Duration> retryDelays,
        @DefaultValue("5s") Duration confirmTimeout) {

    public ConsumerProperties {
        if (retryDelays.stream().anyMatch(delay -> delay.toMillis() < 1)) {
            throw new IllegalArgumentException("consumer.retry-delays must be at least 1ms each, was " + retryDelays);
        }
    }
}
