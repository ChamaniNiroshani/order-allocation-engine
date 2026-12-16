package com.chamani.order_allocation_engine.outbox;

import com.chamani.order_allocation_engine.model.Order;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.tracing.Span;
import io.micrometer.tracing.Tracer;
import io.micrometer.tracing.propagation.Propagator;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Adds an order event to the outbox. {@link #write} requires a running transaction (MANDATORY), so an event can only be
 * stored together with the state change it describes: both commit, or neither does. Nothing is sent from here; the
 * relay does that after the commit (docs/adr/0013).
 *
 * The payload never carries the idempotency key: it is a caller's secret and events leave the service.
 */
@Component
public class OutboxWriter {

    public static final String AGGREGATE_ORDER = "Order";
    public static final int SCHEMA_VERSION = 1;

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;
    private final ObjectProvider<Tracer> tracer;
    private final ObjectProvider<Propagator> propagator;

    public OutboxWriter(JdbcTemplate jdbc, ObjectMapper objectMapper,
                        ObjectProvider<Tracer> tracer, ObjectProvider<Propagator> propagator) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
        this.tracer = tracer;
        this.propagator = propagator;
    }

    /** Stores the event for the order as it is NOW, so call it after the state change. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void write(OutboxEventType type, Order order) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("orderId", order.getOrderId());
        payload.put("itemId", order.getItemId());
        payload.put("quantity", order.getQuantityRequested());
        payload.put("status", order.getStatus().name());
        if (order.getPaymentId() != null) {
            payload.put("paymentId", order.getPaymentId());
        }
        if (order.getFailureReason() != null) {
            payload.put("reason", order.getFailureReason());
        }
        payload.put("occurredAt", Instant.now().toString());

        jdbc.update("""
                        INSERT INTO outbox_event (id, aggregate_type, aggregate_id, event_type, schema_version, payload, traceparent)
                        VALUES (?, ?, ?, ?, ?, CAST(? AS jsonb), ?)
                        """,
                UUID.randomUUID(), AGGREGATE_ORDER, order.getOrderId(), type.wireName(), SCHEMA_VERSION,
                json(payload), currentTraceparent());
    }

    /** Null when nothing is being traced: the relay then starts a new trace. */
    private String currentTraceparent() {
        Tracer activeTracer = tracer.getIfAvailable();
        Propagator activePropagator = propagator.getIfAvailable();
        if (activeTracer == null || activePropagator == null) {
            return null;
        }
        Span span = activeTracer.currentSpan();
        if (span == null) {
            return null;
        }
        Map<String, String> carrier = new HashMap<>();
        activePropagator.inject(span.context(), carrier, Map::put);
        return carrier.get("traceparent");
    }

    private String json(Map<String, Object> payload) {
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not serialize the outbox payload", e);
        }
    }
}
