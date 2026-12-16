package com.chamani.order_allocation_engine.consumer;

import com.chamani.order_allocation_engine.outbox.OutboxEventType;
import com.chamani.order_allocation_engine.outbox.OutboxPublisher;
import com.chamani.order_allocation_engine.outbox.OutboxWriter;
import com.fasterxml.jackson.core.JacksonException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.amqp.core.Message;

import java.io.IOException;
import java.util.UUID;

/** What the consumer needs from a message of {@code oae.events}. */
public record EventMessage(UUID messageId, OutboxEventType type, UUID orderId) {

    /** @throws InvalidMessageException if the message can never be processed */
    public static EventMessage parse(Message message, ObjectMapper objectMapper) {
        var properties = message.getMessageProperties();
        UUID messageId = uuid(properties.getMessageId(), "message-id");

        // the header, not the routing key: a redelivery through a retry queue carries the queue's name there
        Object typeHeader = properties.getHeader(OutboxPublisher.HEADER_EVENT_TYPE);
        OutboxEventType type = ConsumerRabbitConfiguration.EVENTS.stream()
                .filter(event -> event.wireName().equals(String.valueOf(typeHeader)))
                .findFirst()
                .orElseThrow(() -> new InvalidMessageException("Unknown event type: " + typeHeader));

        Object version = properties.getHeader(OutboxPublisher.HEADER_SCHEMA_VERSION);
        if (!(version instanceof Number number) || number.intValue() != OutboxWriter.SCHEMA_VERSION) {
            throw new InvalidMessageException("Unknown schema version: " + version);
        }

        try {
            JsonNode body = objectMapper.readTree(message.getBody());
            return new EventMessage(messageId, type, uuid(body.path("orderId").asText(null), "orderId"));
        } catch (JacksonException e) {
            throw new InvalidMessageException("The body is not JSON");
        } catch (IOException e) {
            throw new InvalidMessageException("The body cannot be read");
        }
    }

    private static UUID uuid(String value, String name) {
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new InvalidMessageException("Missing or malformed " + name);
        }
    }
}
