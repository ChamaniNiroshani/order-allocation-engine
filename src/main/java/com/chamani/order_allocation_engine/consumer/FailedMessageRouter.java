package com.chamani.order_allocation_engine.consumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Moves a message that failed to a retry queue or to the dead-letter queue. The move is a publish with a confirm; only
 * then may the caller acknowledge the original, so the message is never in neither place.
 */
@Component
public class FailedMessageRouter {

    /** How many deliveries of this message have failed. */
    public static final String HEADER_ATTEMPTS = "x-oae-attempts";
    public static final String HEADER_ERROR = "x-oae-error";

    private static final Logger log = LoggerFactory.getLogger(FailedMessageRouter.class);

    private final RabbitTemplate rabbit;
    private final ConsumerProperties properties;

    private final ConsumerMetrics metrics;

    public FailedMessageRouter(RabbitTemplate rabbit, ConsumerProperties properties, ConsumerMetrics metrics) {
        this.metrics = metrics;
        this.rabbit = rabbit;
        this.properties = properties;
    }

    /** A failure that may pass: the next retry queue, or the dead-letter queue after the last one. */
    public boolean retry(Message message, RuntimeException failure) {
        int attempts = attempts(message) + 1;
        if (attempts > properties.retryDelays().size()) {
            log.error("Message {} failed {} times, dead-lettering it: {}", id(message), attempts, describe(failure));
            boolean moved = send(ConsumerRabbitConfiguration.DEAD_LETTER_QUEUE, message, attempts, failure);
            if (moved) {
                metrics.deadLettered(false);
            }
            return moved;
        }
        Duration delay = properties.retryDelays().get(attempts - 1);
        log.warn("Message {} failed (attempt {}), retrying in {} ms: {}",
                id(message), attempts, delay.toMillis(), describe(failure));
        boolean moved = send(ConsumerRabbitConfiguration.retryQueue(delay), message, attempts, failure);
        if (moved) {
            metrics.retried();
        }
        return moved;
    }

    /** A message that can never succeed: to the dead-letter queue at once. */
    public boolean deadLetter(Message message, InvalidMessageException failure) {
        log.error("Message {} cannot be processed, dead-lettering it: {}", id(message), failure.getMessage());
        boolean moved = send(ConsumerRabbitConfiguration.DEAD_LETTER_QUEUE, message, attempts(message) + 1, failure);
        if (moved) {
            metrics.deadLettered(true);
        }
        return moved;
    }

    /** @return whether the broker has the message in {@code queue} */
    private boolean send(String queue, Message message, int attempts, RuntimeException failure) {
        Message copy = MessageBuilder.fromMessage(message)
                .setHeader(HEADER_ATTEMPTS, attempts)
                .setHeader(HEADER_ERROR, describe(failure))
                // a received message does not carry its delivery mode back into a publish
                .setDeliveryMode(MessageDeliveryMode.PERSISTENT)
                .build();
        CorrelationData correlation = new CorrelationData(UUID.randomUUID().toString());
        try {
            rabbit.send("", queue, copy, correlation);
            var confirm = correlation.getFuture().get(properties.confirmTimeout().toMillis(), TimeUnit.MILLISECONDS);
            if (confirm.isAck() && correlation.getReturned() == null) {
                return true;
            }
            log.warn("The broker did not take message {} into {}", id(message), queue);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException | TimeoutException | RuntimeException e) {
            log.warn("Could not move message {} to {}: {}", id(message), queue, e.toString());
        }
        return false;
    }

    private static int attempts(Message message) {
        Object header = message.getMessageProperties().getHeader(HEADER_ATTEMPTS);
        return header instanceof Number number ? number.intValue() : 0;
    }

    private static String id(Message message) {
        return message.getMessageProperties().getMessageId();
    }

    /** The text of our own exceptions only: others could carry data that must not leave the service. */
    private static String describe(RuntimeException failure) {
        return failure instanceof InvalidMessageException || failure instanceof RefundFailedException
                ? failure.getMessage() : failure.getClass().getName();
    }
}
