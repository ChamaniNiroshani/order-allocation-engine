package com.chamani.order_allocation_engine.consumer;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rabbitmq.client.Channel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * Takes events off {@code oae.refunds}. A message is acknowledged only after its database work has committed, so a
 * crash before that means it is delivered again. consumer.enabled=false leaves the messages in the queue.
 */
@Component
public class RefundEventListener {

    public static final String ID = "refundEvents";

    private static final Logger log = LoggerFactory.getLogger(RefundEventListener.class);

    private final RefundEventHandler handler;
    private final ObjectMapper objectMapper;

    public RefundEventListener(RefundEventHandler handler, ObjectMapper objectMapper) {
        this.handler = handler;
        this.objectMapper = objectMapper;
    }

    @RabbitListener(id = ID, queues = ConsumerRabbitConfiguration.QUEUE, ackMode = "MANUAL",
            autoStartup = "${consumer.enabled:true}")
    public void onMessage(Message message, Channel channel) throws IOException {
        long tag = message.getMessageProperties().getDeliveryTag();
        try {
            handler.handle(EventMessage.parse(message, objectMapper));
            channel.basicAck(tag, false);
        } catch (InvalidMessageException e) {
            log.error("Rejected message {}: {}", message.getMessageProperties().getMessageId(), e.getMessage());
            channel.basicReject(tag, false);
        } catch (RuntimeException e) {
            log.warn("Could not process message {}, it goes back to the queue: {}",
                    message.getMessageProperties().getMessageId(), e.toString());
            channel.basicNack(tag, false, true);
        }
    }
}
