package com.chamani.order_allocation_engine.outbox;

import java.time.Instant;
import java.util.UUID;

/** A pending row of {@code outbox_event}, as the relay reads it. */
public record OutboxEvent(UUID id, UUID aggregateId, String eventType, int schemaVersion, String payload,
                          String traceparent, Instant createdAt, int attempts) {
}
