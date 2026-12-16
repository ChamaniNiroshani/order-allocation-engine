package com.chamani.order_allocation_engine.outbox;

import io.micrometer.tracing.Span;
import io.micrometer.tracing.propagation.Propagator;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * Sends one outbox event to the {@code oae.events} exchange with a publisher confirm
 * (spring.rabbitmq.publisher-confirm-type=correlated, publisher-returns and template.mandatory).
 *
 * The message: message-id = the outbox id (consumers deduplicate on it), routing key and type = the event type,
 * content-type JSON, persistent, headers {@code event-type}, {@code schema-version} and, when known, {@code traceparent}.
 */
@Component
public class OutboxPublisher {

    public static final String HEADER_EVENT_TYPE = "event-type";
    public static final String HEADER_SCHEMA_VERSION = "schema-version";
    public static final String HEADER_TRACEPARENT = "traceparent";

    private final RabbitTemplate rabbit;
    private final ObjectProvider<Propagator> propagator;

    public OutboxPublisher(RabbitTemplate rabbit, ObjectProvider<Propagator> propagator) {
        this.rabbit = rabbit;
        this.propagator = propagator;
    }

    /**
     * @return completes when the broker has confirmed the message; completes exceptionally if it refused it or could
     *         not route it to any queue
     * @throws org.springframework.amqp.AmqpException if the message could not be sent at all (e.g. no broker)
     */
    public CompletableFuture<Void> publish(OutboxEvent event) {
        Map<String, String> traceHeaders = new HashMap<>();
        Span span = startSpan(event, traceHeaders);
        CorrelationData correlation = new CorrelationData(event.id().toString());
        try {
            rabbit.send(OutboxRabbitConfiguration.EXCHANGE, event.eventType(), message(event, traceHeaders), correlation);
        } catch (RuntimeException e) {
            end(span, e);
            throw e;
        }
        return correlation.getFuture()
                .thenAccept(confirm -> {
                    if (!confirm.isAck()) {
                        throw new IllegalStateException("The broker refused the message: " + confirm.getReason());
                    }
                    if (correlation.getReturned() != null) {
                        throw new IllegalStateException("Unroutable: " + correlation.getReturned().getReplyText()
                                + " (no queue is bound for " + event.eventType() + ")");
                    }
                })
                .whenComplete((ok, failure) -> end(span, failure));
    }

    private Message message(OutboxEvent event, Map<String, String> traceHeaders) {
        MessageBuilder builder = MessageBuilder.withBody(event.payload().getBytes(StandardCharsets.UTF_8));
        Message message = builder
                .setMessageId(event.id().toString())
                .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                .setContentEncoding(StandardCharsets.UTF_8.name())
                .setType(event.eventType())
                .setTimestamp(Date.from(event.createdAt()))
                .setDeliveryMode(MessageDeliveryMode.PERSISTENT)
                .setHeader(HEADER_EVENT_TYPE, event.eventType())
                .setHeader(HEADER_SCHEMA_VERSION, event.schemaVersion())
                .build();
        traceHeaders.forEach(message.getMessageProperties()::setHeader);
        return message;
    }

    /**
     * A producer span in the trace of the request that wrote the event, and the headers that let a consumer continue
     * it. Without a tracer the stored traceparent is passed on unchanged.
     */
    private Span startSpan(OutboxEvent event, Map<String, String> headers) {
        Map<String, String> stored = event.traceparent() == null
                ? Map.of() : Map.of(HEADER_TRACEPARENT, event.traceparent());
        Propagator activePropagator = propagator.getIfAvailable();
        if (activePropagator == null) {
            headers.putAll(stored);
            return null;
        }
        Span span = activePropagator.extract(stored, Map::get)
                .name("outbox.publish " + event.eventType())
                .kind(Span.Kind.PRODUCER)
                .tag("messaging.message.id", event.id().toString())
                .start();
        activePropagator.inject(span.context(), headers, Map::put);
        if (headers.isEmpty()) {
            headers.putAll(stored);
        }
        return span;
    }

    private static void end(Span span, Throwable failure) {
        if (span == null) {
            return;
        }
        if (failure != null) {
            span.error(failure);
        }
        span.end();
    }
}
