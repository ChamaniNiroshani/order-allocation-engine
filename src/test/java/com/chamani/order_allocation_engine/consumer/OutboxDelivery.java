package com.chamani.order_allocation_engine.consumer;

import com.chamani.order_allocation_engine.outbox.OutboxPublisher;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.jdbc.core.JdbcTemplate;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

/** Hands an order's outbox rows to the consumer as the messages the relay would publish, without a broker. */
public final class OutboxDelivery {

    private OutboxDelivery() {
    }

    public static List<IdempotentConsumer.Outcome> deliver(JdbcTemplate jdbc, RefundEventHandler handler,
                                                           ObjectMapper objectMapper, UUID orderId) {
        List<Message> messages = jdbc.query("""
                SELECT id, event_type, schema_version, payload::text AS payload FROM outbox_event
                 WHERE aggregate_id = ? AND event_type IN ('ReservationExpired', 'LatePaymentReceived')
                 ORDER BY created_at
                """, (rs, row) -> MessageBuilder.withBody(rs.getString("payload").getBytes(StandardCharsets.UTF_8))
                .setMessageId(rs.getString("id"))
                .setHeader(OutboxPublisher.HEADER_EVENT_TYPE, rs.getString("event_type"))
                .setHeader(OutboxPublisher.HEADER_SCHEMA_VERSION, rs.getInt("schema_version"))
                .build(), orderId);
        return messages.stream().map(message -> handler.handle(EventMessage.parse(message, objectMapper))).toList();
    }
}
